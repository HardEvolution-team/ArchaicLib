package com.electrifiedded.archaiclib.haev.ree;

import com.electrifiedded.archaiclib.haev.api.ree.magnetics.IronMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.Magnetics;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticCore;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticEffectsSink;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticItemMass;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticSolution;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * The world half of the magnetics core — turns a solved {@link MagneticSolution} into heat, melting,
 * and item attraction. Injected into {@code ReeNetworkManager} at mod init (like the wire sync/rebuild
 * sinks), so {@code api.ree.magnetics} stays World-free.
 *
 * <p>Everything here is emergent from the physics the network already solved:
 * <ul>
 *   <li><b>Heat.</b> Each core absorbs its core-loss power {@code P} over the solve interval; the
 *       temperature integrates by Newton's law toward an ambient using its heat capacity and exposed
 *       surface area. DC coils dissipate no core loss, so a DC electromagnet never heats — only AC
 *       does.</li>
 *   <li><b>Melting.</b> When a core reaches iron's melting point its iron voxels are removed from the
 *       wire store and replaced with lava — the induction furnace.</li>
 *   <li><b>Attraction.</b> An energized core (any current, AC or DC) pulls nearby items whose ore
 *       dictionary marks them iron toward the core, with a pull that scales with {@code B²}.</li>
 * </ul>
 */
public final class MagneticWorldEffects implements MagneticEffectsSink {

    /** Solve interval in ticks (matches ReeNetworkManager INTERVAL) → seconds for the heat integral. */
    private static final double DT_SECONDS = 4 / 20.0;
    private static final double AMBIENT_C = 20.0;

    /** Attraction reach, blocks. */
    private static final double ATTRACT_RANGE = 5.0;
    /** EntityItem integration guard: cap velocity change per solve, not the physical force itself. */
    private static final double MAX_ACCELERATION = 40.0;
    /** Only this fraction of weight must be overcome to make an item start sliding toward the pole. */
    private static final double CAPTURE_FRACTION = 0.05;

    /**
     * Gameplay thermal compression for CORE heating, × power. Pure physics says an iron rod of our
     * scale weighs ~100 kg and needs kilowatts for HOURS to reach 1538 °C — realistic, unplayable.
     * This multiplier compresses the furnace experience: at ~600 Hz with a saturated core the melt
     * takes minutes; weaker drives just glow through the stages below. Applies ONLY to core-loss
     * absorption — wire I²R heating stays at real-world physics.
     */
    public static final double CORE_POWER_SCALE = 60.0;

    /** Core glow thresholds (°C) for particle feedback, mirroring the wire stages. */
    private static final double CORE_GLOW_C = 400.0;
    private static final double CORE_RED_HOT_C = 900.0;

    public MagneticWorldEffects() {}

    // ------------------------------------------------------------------
    // MagneticEffectsSink
    // ------------------------------------------------------------------

    @Override
    public double coreTemperature(World world, long cellKey) {
        if (world == null || world.isRemote) return AMBIENT_C;
        return CoreHeatSavedData.forWorld(world).get(cellKey, AMBIENT_C);
    }

    @Override
    public void apply(World world, MagneticSolution solution) {
        if (world == null || world.isRemote) return;
        CoreHeatSavedData heat = CoreHeatSavedData.forWorld(world);

        // Hot-core snapshot for the client's red-hot rendering, broadcast every ~2 s.
        long[] hotKeys = null;
        int[] hotTemps = null;
        boolean broadcast = world.getTotalWorldTime() % 40 == 0;
        List<Long> keysOut = broadcast ? new ArrayList<>() : null;
        List<Integer> tempsOut = broadcast ? new ArrayList<>() : null;

        for (int c = 0; c < solution.cores().size(); c++) {
            MagneticCore core = solution.cores().get(c);
            long key = core.canonicalKey();
            double t = heat.get(key, AMBIENT_C);

            // Integrate loss power and still-air cooling in the thermally correct closed form.
            // Newton cooling is C·dT/dt = P - G·(T-Tamb), where C = m·c is the heat capacity and
            // G = h·surface is the thermal conductance. Therefore τ = C/G and T∞ = Tamb + P/G.
            // The previous code accidentally divided P·τ by C (effectively P/G/C), so even kilowatts
            // changed a core's equilibrium by about one degree and an induction furnace could never
            // melt. Use a square-prism surface estimate: 2 end faces + four side faces.
            double p = Math.max(0, solution.lossWatts()[c]) * CORE_POWER_SCALE;
            double mass = IronMaterial.DENSITY * core.volumeM3();
            double side = Math.sqrt(Math.max(0, core.crossSectionM2()));
            double surfaceM2 = 2.0 * core.crossSectionM2() + 4.0 * side * core.lengthM();
            double conductance = IronMaterial.CONVECTION_H * surfaceM2;
            if (mass > 0 && conductance > 0) {
                double heatCapacity = mass * IronMaterial.SPECIFIC_HEAT;
                double tau = heatCapacity / conductance;
                double tInf = AMBIENT_C + p / conductance;
                double alpha = Math.exp(-DT_SECONDS / tau);
                t = tInf + (t - tInf) * alpha;
            }

            if (t >= IronMaterial.MELTING_POINT_C) {
                melt(world, core);
                heat.remove(key);
                continue;
            }
            heat.set(key, t);
            coreGlowParticles(world, core, t);

            if (broadcast && t > 120.0) {
                for (long ck : core.cellKeys()) { keysOut.add(ck); tempsOut.add((int) t); }
            }

            // Attraction: pull nearby iron items toward the core if it carries any field.
            double b = solution.fluxB()[c];
            if (Math.abs(b) > 1e-4) attractIron(world, core, b);
        }

        if (broadcast && !keysOut.isEmpty()) {
            com.electrifiedded.archaiclib.haev.example.ree.net.ReeNetwork.CHANNEL.sendToAll(
                    new com.electrifiedded.archaiclib.haev.example.ree.net.ReeNetwork.CoreHeatMessage(
                            keysOut.stream().mapToLong(Long::longValue).toArray(),
                            tempsOut.stream().mapToInt(Integer::intValue).toArray()));
        }
    }

    /** Staged hot-core feedback: smoke wisps past ~400 °C, flame + sizzle past ~900 °C. */
    private void coreGlowParticles(World world, MagneticCore core, double tempC) {
        if (tempC < CORE_GLOW_C || !(world instanceof net.minecraft.world.WorldServer ws)) return;
        double s = IronMaterial.VOXEL_SIZE;
        double x = core.axisPointX() * s + 0.5 / 16.0;
        double y = core.axisPointY() * s + 0.5 / 16.0;
        double z = core.axisPointZ() * s + 0.5 / 16.0;
        // Glow and smoke are drawn client-side from the synced core heat (shaders); here only sound.
        if (tempC >= CORE_RED_HOT_C && world.rand.nextInt(4) == 0) {
            world.playSound(null, x, y, z, com.electrifiedded.archaiclib.haev.example.ree.ReeSounds.SIZZLE, SoundCategory.BLOCKS, 0.3f, 0.8f);
        }
    }

    // ------------------------------------------------------------------
    // Melting → lava
    // ------------------------------------------------------------------

    /** Melt = the core vaporises into falling molten-metal particles. No lava block. */
    private void melt(World world, MagneticCore core) {
        double s = IronMaterial.VOXEL_SIZE;
        for (long cellKey : core.cellKeys()) {
            BlockPos bp = blockOf(cellKey);
            int lx = localX(cellKey), ly = localY(cellKey), lz = localZ(cellKey);
            ReeWireManager.INSTANCE.remove(world, bp, WireVoxel.iron(lx, ly, lz));
            if (!(world instanceof net.minecraft.world.WorldServer ws)) continue;
            double x = bp.getX() + (lx + 0.5) * s;
            double y = bp.getY() + (ly + 0.5) * s;
            double z = bp.getZ() + (lz + 0.5) * s;
            // Molten splash: glowing drips with gravity + a burst of smoke and flame.
            if (world.rand.nextInt(6) == 0) {
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_MOLTEN, x, y, z, 0.5f, 2f, 0xA0A0A0);
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_SMOKE, x, y, z, 0.8f, 4f);
            }
        }
        Vec3d c = coreCenter(core);
        world.playSound(null, c.x, c.y, c.z, SoundEvents.BLOCK_LAVA_EXTINGUISH,
                SoundCategory.BLOCKS, 0.8f, 0.7f);
    }

    // ------------------------------------------------------------------
    // Attraction
    // ------------------------------------------------------------------

    private void attractIron(World world, MagneticCore core, double fluxB) {
        Vec3d center = coreCenter(core);
        AxisAlignedBB box = new AxisAlignedBB(
                center.x - ATTRACT_RANGE, center.y - ATTRACT_RANGE, center.z - ATTRACT_RANGE,
                center.x + ATTRACT_RANGE, center.y + ATTRACT_RANGE, center.z + ATTRACT_RANGE);
        List<EntityItem> items = world.getEntitiesWithinAABB(EntityItem.class, box);
        for (EntityItem e : items) {
            ItemStack stack = e.getItem();
            double massKg = MagneticItemMass.massKg(stack);
            if (massKg <= 0) continue;

            Vec3d to = new Vec3d(center.x - e.posX, center.y - e.posY, center.z - e.posZ);
            double distance = Math.sqrt(to.x * to.x + to.y * to.y + to.z * to.z);
            if (distance < 1e-3 || distance > ATTRACT_RANGE || !hasClearPath(world, center, e)) continue;

            // Outside the pole the core is a softened dipole: B falls as 1/r³, so F~B² as 1/r⁶.
            // The pure helper clamps the finite pole radius and prevents a point-pole singularity.
            double localB = Magnetics.poleField(fluxB, core.crossSectionM2(), distance);
            double force = Magnetics.attractionForce(localB, core.crossSectionM2());
            double captureForce = massKg * 9.80665 * CAPTURE_FRACTION;
            if (force < captureForce) continue;

            double acceleration = Math.min(force / massKg, MAX_ACCELERATION);
            double deltaV = acceleration * DT_SECONDS;
            Vec3d dir = to.scale(1.0 / distance);
            e.motionX += dir.x * deltaV;
            e.motionY += dir.y * deltaV;
            e.motionZ += dir.z * deltaV;
            e.velocityChanged = true;
        }
    }

    /** Solid blocks shield the simple pole model: items cannot be pulled through a wall. */
    private static boolean hasClearPath(World world, Vec3d center, EntityItem item) {
        net.minecraft.util.math.RayTraceResult hit = world.rayTraceBlocks(center,
                new Vec3d(item.posX, item.posY + item.height * 0.5, item.posZ), false, true, false);
        return hit == null;
    }

    // ------------------------------------------------------------------
    // Cell-key geometry
    // ------------------------------------------------------------------

    private static Vec3d coreCenter(MagneticCore core) {
        double s = IronMaterial.VOXEL_SIZE;
        // axisPoint* are in global pixel coordinates (block*16 + local); convert to world coords.
        return new Vec3d(core.axisPointX() * s, core.axisPointY() * s, core.axisPointZ() * s);
    }

    private static BlockPos blockOf(long cellKey) {
        return BlockPos.fromLong(cellKey >> 12);
    }
    private static int localX(long cellKey) { return (int) (cellKey & 0xF); }
    private static int localY(long cellKey) { return (int) ((cellKey >> 4) & 0xF); }
    private static int localZ(long cellKey) { return (int) ((cellKey >> 8) & 0xF); }
}

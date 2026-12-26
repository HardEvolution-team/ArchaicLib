package com.electrifiedded.archaiclib.haev.ree;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.network.WireHeatSink;
import com.electrifiedded.archaiclib.haev.api.ree.network.WireThermal;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The world half of per-segment wire heating — turns solved copper-edge currents into segment
 * temperatures, staged visual feedback, and melting. Injected into {@code ReeNetworkManager} at mod
 * init (like {@code MagneticWorldEffects}), so the pure api stays World-free.
 *
 * <p><b>Physics.</b> Each edge's I²R watts are split half to each endpoint segment; every segment
 * integrates Newton cooling in closed form via {@link WireThermal#stepWithPower}, with mass and
 * skin area from its {@link WireMaterial}. A 1 mm² copper strand melts around 430 A — real fusing
 * behaviour, not an arbitrary threshold.
 *
 * <p><b>Staged feedback</b> as temperature climbs: WARM → nothing yet (client colour shift is the
 * renderer's job), GLOWING → smoke wisps, RED_HOT → smoke burst + sizzle, MELT → fire-extinguish
 * hiss + smoke puff as the strand vaporizes. Melted segments are removed through
 * {@code ReeWireManager.remove} (the same path as a player breaking wire), so a burnout
 * automatically dirties the grid and any split halves re-solve as independent islands next tick.
 *
 * <p><b>Melting drops nothing</b> (documented choice): the strand burned away — vaporizing keeps
 * burnouts from being farmable.
 */
public final class WireWorldEffects implements WireHeatSink {

    /** Solve interval ticks (matches ReeNetworkManager.INTERVAL) → seconds for the heat integral. */
    private static final double DT_SECONDS = 4 / 20.0;
    /** One spool-wire segment is one pixel step of the default material. */
    private static final double SEGMENT_LENGTH_M = WireMaterial.VOXEL_SIZE_M;
    private static final double AMBIENT_C = WireThermal.AMBIENT_C;

    public WireWorldEffects() {}

    @Override
    public double temperatureOf(World world, long cellKey) {
        if (world == null || world.isRemote) return AMBIENT_C;
        return WireHeatSavedData.forWorld(world).get(cellKey, AMBIENT_C);
    }

    @Override
    public void apply(World world, List<CircuitAssembler.ConductorEdge> edges, double[] edgeCurrentsA) {
        if (world == null || world.isRemote) return;
        WireHeatSavedData heat = WireHeatSavedData.forWorld(world);
        ambientCache.clear();
        this.world = world;

        // 1. Integrate every touched segment once. A cell interior to a run touches two edges and
        //    collects exactly half of each — its full dissipation; endpoints collect one half.
        Set<Long> touched = new HashSet<>();
        for (int i = 0; i < edges.size(); i++) {
            CircuitAssembler.ConductorEdge e = edges.get(i);
            integrate(heat, e.keyA(), edgeCurrentsA[i], e.ohms());
            integrate(heat, e.keyB(), edgeCurrentsA[i], e.ohms());
            touched.add(e.keyA());
            touched.add(e.keyB());
        }

        // 2. Staged effects + melt pass over everything this solve heated; hot cells go to clients,
        //    which draw incandescence and insulation smoke with shaders.
        java.util.List<Long> hotKeys = new java.util.ArrayList<>();
        java.util.List<Float> hotTemps = new java.util.ArrayList<>();
        for (long key : touched) {
            double t = heat.get(key, AMBIENT_C);
            if (t > 60 && hotKeys.size() < 4000) { hotKeys.add(key); hotTemps.add((float) t); }
            BlockPos bp = blockOf(key);
            int lx = localX(key), ly = localY(key), lz = localZ(key);
            if (WireThermal.isMolten(t, WireMaterial.COPPER)) {
                melt(world, bp, lx, ly, lz);
                heat.remove(key);
                continue;
            }
            playStageEffects(world, bp, lx, ly, lz, t);
        }
        if (!touched.isEmpty()) heat.pruneCooled(AMBIENT_C);
        if (!hotKeys.isEmpty() && world instanceof WorldServer ws) {
            long[] k = hotKeys.stream().mapToLong(Long::longValue).toArray();
            float[] tt = new float[hotTemps.size()];
            for (int i = 0; i < tt.length; i++) tt[i] = hotTemps.get(i);
            BlockPos c = blockOf(k[0]);
            com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendWireHeat(ws, k, tt, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5);
        }
    }

    /** Integrate one segment by the power dissipated on ONE of its edges (half its total). */
    private void integrate(WireHeatSavedData heat, long cellKey, double currentA, double ohms) {
        double t = heat.get(cellKey, AMBIENT_C);
        // ρ(T): a hot strand's resistance (and so its I²R) rises with temperature.
        double hot = ohms * WireMaterial.COPPER.resistivityAt(t) / WireMaterial.COPPER.resistivityOhmM();
        double power = currentA * currentA * hot / 2.0;
        long block = cellKey >> 12;
        double amb = ambientCache.computeIfAbsent(block, b -> WireThermal.ambientAt(world, b));
        heat.set(cellKey, WireThermal.stepWithPower(t, power, WireMaterial.COPPER,
                DT_SECONDS, SEGMENT_LENGTH_M, amb));
    }

    private final java.util.Map<Long, Double> ambientCache = new java.util.HashMap<>();
    private World world;

    /** Remove a molten segment through the standard edit path so the grid rebuilds correctly. */
    private void melt(World world, BlockPos bp, int lx, int ly, int lz) {
        ReeWireManager mgr = ReeWireManager.INSTANCE;
        WireVoxel v = mgr.store(world).voxelAt(bp.toLong(), lx, ly, lz);
        if (v == null || v.isIron()) return;
        mgr.remove(world, bp, v); // marks save data dirty + triggers the connectivity rebuild
        // Burnout feedback: a hiss (or steam sizzle under water) and a smoke puff where it was.
        boolean underwater = world.getBlockState(bp).getMaterial().isLiquid();
        playSound(world, x(bp, lx), y(bp, ly), z(bp, lz),
                underwater ? SoundEvents.BLOCK_FIRE_EXTINGUISH : SoundEvents.ENTITY_GENERIC_EXPLODE,
                underwater ? 0.6f : 0.4f, 1.0f);
        if (world instanceof WorldServer ws) {
            com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_MOLTEN, x(bp, lx), y(bp, ly), z(bp, lz), 0.2f, 2f,
                    WireMaterial.COPPER.color());
            com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_SMOKE, x(bp, lx), y(bp, ly), z(bp, lz), 0.5f, 3f);
        }
    }

    // ------------------------------------------------------------------
    // Staged visual/audio feedback (server-side dispatch → nearby clients)
    // ------------------------------------------------------------------

    private void playStageEffects(World world, BlockPos bp, int lx, int ly, int lz, double tempC) {
        // Visuals are client shaders (synced heat); only the red-hot sizzle is played from here.
        if (WireThermal.stageOf(tempC) == WireThermal.Stage.RED_HOT && world.rand.nextInt(8) == 0) {
            playSound(world, x(bp, lx), y(bp, ly), z(bp, lz), com.electrifiedded.archaiclib.haev.example.ree.ReeSounds.SIZZLE, 0.25f, 1.3f);
        }
    }

    private static void playSound(World world, double x, double y, double z,
                                  net.minecraft.util.SoundEvent event, float volume, float pitch) {
        world.playSound(null, x, y, z, event, SoundCategory.BLOCKS, volume, pitch);
    }

    // ------------------------------------------------------------------
    // Cell-key geometry (same packing as CircuitAssembler.cellKey)
    // ------------------------------------------------------------------

    private static double x(BlockPos bp, int lx) { return bp.getX() + (lx + 0.5) / 16.0; }
    private static double y(BlockPos bp, int ly) { return bp.getY() + (ly + 0.5) / 16.0; }
    private static double z(BlockPos bp, int lz) { return bp.getZ() + (lz + 0.5) / 16.0; }

    private static BlockPos blockOf(long cellKey) { return BlockPos.fromLong(cellKey >> 12); }
    private static int localX(long cellKey) { return (int) (cellKey & 0xF); }
    private static int localY(long cellKey) { return (int) ((cellKey >> 4) & 0xF); }
    private static int localZ(long cellKey) { return (int) ((cellKey >> 8) & 0xF); }
}

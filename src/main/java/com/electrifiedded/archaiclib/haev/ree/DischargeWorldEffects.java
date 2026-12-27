package com.electrifiedded.archaiclib.haev.ree;

import com.electrifiedded.archaiclib.haev.api.ree.arc.AirField;
import com.electrifiedded.archaiclib.haev.api.ree.arc.ArcMedium;
import com.electrifiedded.archaiclib.haev.api.ree.arc.ArcPhysics;
import com.electrifiedded.archaiclib.haev.api.ree.arc.DischargeSink;
import com.electrifiedded.archaiclib.haev.api.ree.arc.Discharges;
import com.electrifiedded.archaiclib.haev.api.ree.network.WireThermal;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.example.ree.ReeSounds;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * World half of the discharge physics: what a bare conductor can strike (earth, water, metal, stone),
 * what a discharge path crosses (air, water, wood, stone, char), and what discharges do to the world —
 * fire, charring, burns, electrocution, boiling water, insulation burning off, wires melting — with
 * every visual pushed to clients as shader effects ({@link ReeFxNetwork}), never vanilla particles.
 */
public final class DischargeWorldEffects implements DischargeSink {

    public static final DamageSource SHOCK = new DamageSource("archaiclib.shock").setDamageBypassesArmor();
    public static final DamageSource ARC = new DamageSource("archaiclib.arc").setFireDamage().setDamageBypassesArmor();

    private static final double MAX_REACH = Discharges.MAX_GAP_M;
    /** Contact radius of a wire touching a surface, m. */
    private static final double CONTACT_RADIUS = 0.01;
    /** A point closer than this to a block face touches it. */
    private static final double TOUCH_M = 0.012;
    /** PVC/rubber insulation burns off above this, °C. */
    public static final double INSULATION_BURN_C = 330;
    /** Energy (J) that fully carbonises one wood block along a discharge path. */
    private static final double CHAR_J = 4000;

    private static final double[][] DIRS;
    static {
        List<double[]> d = new ArrayList<>();
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            int nz = Math.abs(x) + Math.abs(y) + Math.abs(z);
            if (nz == 0 || nz == 2) continue; // 6 axes + 8 diagonals
            double l = Math.sqrt(nz);
            d.add(new double[]{x / l, y / l, z / l});
        }
        DIRS = d.toArray(new double[0][]);
    }

    private final Random rnd = new Random();
    /** Carbonisation of wood blocks by discharge energy, 0..1 (≥1: conducting char). */
    private final Map<Long, Double> charring = new HashMap<>();

    // ------------------------------------------------------------------ materials

    /** The discharge material of a block, or null for air / passable stuff. */
    ArcMedium.Material materialOf(World world, BlockPos pos, IBlockState st) {
        Material m = st.getMaterial();
        if (m == Material.AIR) return null;
        Double ch = charring.get(pos.toLong());
        if (ch != null && ch >= 1) return ArcMedium.CARBON;
        if (m == Material.WATER) return salty(world, pos) ? ArcMedium.SEA_WATER : ArcMedium.WATER;
        if (m == Material.LAVA) return ArcMedium.LAVA;
        if (st.getBlock() == Blocks.REDSTONE_BLOCK) return ArcMedium.REDSTONE;
        if (m == Material.IRON || m == Material.ANVIL) return ArcMedium.METAL;
        if (st.getBlock() == Blocks.OBSIDIAN) return ArcMedium.OBSIDIAN;
        if (m == Material.GROUND || m == Material.GRASS) return ArcMedium.SOIL;
        if (m == Material.SAND) return ArcMedium.SAND;
        if (m == Material.CLAY) return ArcMedium.CLAY;
        if (m == Material.ROCK) return ArcMedium.STONE;
        if (m == Material.GLASS) return ArcMedium.GLASS;
        if (m == Material.ICE || m == Material.PACKED_ICE) return ArcMedium.ICE;
        if (m == Material.SNOW || m == Material.CRAFTED_SNOW) return ArcMedium.SNOW;
        if (m == Material.WOOD) return ArcMedium.WOOD;
        if (m == Material.LEAVES || m == Material.CACTUS || m == Material.GOURD) return ArcMedium.LEAVES;
        if (m == Material.CLOTH || m == Material.CARPET) return ArcMedium.WOOL;
        if (!m.blocksMovement()) return null; // plants, torches, rails: the air around them breaks down
        return ArcMedium.STONE;
    }

    /** The material at an exact point: partial blocks (slabs, fences) only count inside their shape. */
    ArcMedium.Material materialAt(World world, double x, double y, double z, BlockPos.MutableBlockPos mp) {
        mp.setPos(Math.floor(x), Math.floor(y), Math.floor(z));
        if (mp.getY() < 0 || mp.getY() >= world.getHeight()) return null;
        if (!world.isBlockLoaded(mp)) return ArcMedium.STONE;
        IBlockState st = world.getBlockState(mp);
        ArcMedium.Material m = materialOf(world, mp, st);
        if (m == null || st.isFullCube() || st.getMaterial().isLiquid()) return m;
        AxisAlignedBB bb = st.getBoundingBox(world, mp);
        double lx = x - mp.getX(), ly = y - mp.getY(), lz = z - mp.getZ();
        return lx >= bb.minX && lx <= bb.maxX && ly >= bb.minY && ly <= bb.maxY && lz >= bb.minZ && lz <= bb.maxZ ? m : null;
    }

    /**
     * Whether touching this body grounds a conductor. Soil, water, clay, sand, lava, char are part of
     * the earth; a metal block is usually a machine casing or a stand — it conducts along a discharge
     * path but is not by itself a ground.
     */
    private static boolean earthy(ArcMedium.Material m) {
        return m != ArcMedium.METAL && m != ArcMedium.REDSTONE;
    }

    private static boolean wet(World world, BlockPos pos) {
        return world.isRainingAt(pos.up()) || world.isRainingAt(pos);
    }

    private static boolean salty(World w, BlockPos p) {
        Biome b = w.getBiome(p);
        return BiomeDictionary.hasType(b, BiomeDictionary.Type.OCEAN) || BiomeDictionary.hasType(b, BiomeDictionary.Type.BEACH);
    }

    // ------------------------------------------------------------------ surroundings

    @Override
    public Env environment(World world, double x, double y, double z) {
        BlockPos here = new BlockPos(Math.floor(x), Math.floor(y), Math.floor(z));
        double tempC = WireThermal.ambientAt(world, here.toLong());
        boolean rain = wet(world, here);
        Discharges.Air air = new Discharges.Air(ArcPhysics.pressureAt(y - 63), tempC, rain ? 17 : 11);
        if (!world.isBlockLoaded(here)) return new Env(null, Double.POSITIVE_INFINITY, false, air);
        // Inside a body: it conducts (water, soil) or holds the conductor (stone, wood) — no arc from here.
        ArcMedium.Material inside = materialAt(world, x, y, z, new BlockPos.MutableBlockPos());
        if (inside != null) {
            boolean w = rain || inside == ArcMedium.WATER || inside == ArcMedium.SEA_WATER;
            double leak = inside.conductive(w) && earthy(inside) ? ArcMedium.earthOhms(inside, w, CONTACT_RADIUS * 2) : Double.POSITIVE_INFINITY;
            return new Env(null, leak, inside == ArcMedium.WATER || inside == ArcMedium.SEA_WATER, air);
        }
        // Touching a face of a conductive body: grounded through its spreading resistance.
        double fx = x - here.getX(), fy = y - here.getY(), fz = z - here.getZ();
        double leak = Double.POSITIVE_INFINITY;
        for (EnumFacing f : EnumFacing.VALUES) {
            double d = switch (f) {
                case DOWN -> fy; case UP -> 1 - fy; case NORTH -> fz; case SOUTH -> 1 - fz; case WEST -> fx; case EAST -> 1 - fx;
            };
            if (d > TOUCH_M) continue;
            BlockPos n = here.offset(f);
            ArcMedium.Material m = materialAt(world, x + f.getXOffset() * 0.02, y + f.getYOffset() * 0.02,
                    z + f.getZOffset() * 0.02, new BlockPos.MutableBlockPos());
            if (m != null && m.conductive(rain) && earthy(m)) leak = Math.min(leak, ArcMedium.earthOhms(m, rain, CONTACT_RADIUS));
        }
        if (Double.isFinite(leak)) return new Env(null, leak, false, air);
        // Nearest surface it could strike, along 14 directions (DDA through blocks).
        Discharges.Earth best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (double[] d : DIRS) {
            Hit h = firstSurface(world, x, y, z, d[0], d[1], d[2], MAX_REACH);
            if (h == null) continue;
            boolean w = rain || h.mat == ArcMedium.WATER || h.mat == ArcMedium.SEA_WATER;
            boolean cond = h.mat.conductive(w);
            double score = h.t * (cond ? 1.0 : 1.4);
            if (score < bestScore) {
                bestScore = score;
                ArcMedium.Path p = new ArcMedium.Path(h.t, 0, 0, false, false);
                // A dielectric surface (stone, dry wood) still takes the spark; the current then has to
                // leak through it to true earth — a huge resistance, so only sparks, never a power arc.
                best = new Discharges.Earth(x + d[0] * h.t, y + d[1] * h.t, z + d[2] * h.t, p,
                        ArcMedium.earthOhms(h.mat, w, CONTACT_RADIUS * 2));
            }
        }
        return new Env(best, Double.POSITIVE_INFINITY, false, air);
    }

    private record Hit(double t, ArcMedium.Material mat, BlockPos pos) {}

    /** First block surface along a ray (Amanatides–Woo DDA), within {@code max} m. */
    private Hit firstSurface(World world, double x, double y, double z, double dx, double dy, double dz, double max) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        int sx = dx > 0 ? 1 : dx < 0 ? -1 : 0, sy = dy > 0 ? 1 : dy < 0 ? -1 : 0, sz = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tx = sx == 0 ? Double.MAX_VALUE : ((sx > 0 ? bx + 1 - x : x - bx) / Math.abs(dx));
        double ty = sy == 0 ? Double.MAX_VALUE : ((sy > 0 ? by + 1 - y : y - by) / Math.abs(dy));
        double tz = sz == 0 ? Double.MAX_VALUE : ((sz > 0 ? bz + 1 - z : z - bz) / Math.abs(dz));
        double ddx = sx == 0 ? Double.MAX_VALUE : 1 / Math.abs(dx), ddy = sy == 0 ? Double.MAX_VALUE : 1 / Math.abs(dy),
                ddz = sz == 0 ? Double.MAX_VALUE : 1 / Math.abs(dz);
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 24; i++) {
            double t;
            if (tx <= ty && tx <= tz) { bx += sx; t = tx; tx += ddx; }
            else if (ty <= tz) { by += sy; t = ty; ty += ddy; }
            else { bz += sz; t = tz; tz += ddz; }
            if (t > max) return null;
            mp.setPos(bx, by, bz);
            if (by < 0 || by >= world.getHeight() || !world.isBlockLoaded(mp)) return null;
            ArcMedium.Material m = materialOf(world, mp, world.getBlockState(mp));
            if (m != null) return new Hit(Math.max(0.002, t), m, mp.toImmutable());
        }
        return null;
    }

    @Override
    public Discharges.Probe probe(World world) {
        return new Discharges.Probe() {
            @Override
            public ArcMedium.Path path(double ax, double ay, double az, double bx, double by, double bz) {
                return walk(world, ax, ay, az, bx, by, bz, null);
            }

            @Override
            public boolean solid(double x, double y, double z) {
                return materialAt(world, x, y, z, new BlockPos.MutableBlockPos()) != null;
            }

            @Override
            public double airScale(double ax, double ay, double az, double bx, double by, double bz) {
                // Flames themselves, then what they and earlier discharges left in the air.
                double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
                int n = Math.max(1, Math.min(24, (int) Math.ceil(len / 0.06)));
                BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
                AirField f = AirWorldEffects.INSTANCE.fieldIfPresent(world);
                if (f != null && f.isEmpty()) f = null;
                double amb = f == null ? 20 : WireThermal.ambientAt(world, new BlockPos(ax, ay, az).toLong());
                double sum = 0;
                for (int i = 0; i < n; i++) {
                    double t = (i + 0.5) / n, x = ax + (bx - ax) * t, y = ay + (by - ay) * t, z = az + (bz - az) * t;
                    mp.setPos(Math.floor(x), Math.floor(y), Math.floor(z));
                    double k = y >= 0 && y < world.getHeight() ? flameFactor(world, mp, x, y, z) : 1;
                    if (f != null) k *= f.breakdownFactor(x, y, z, amb);
                    sum += k;
                }
                return sum / n;
            }

            @Override
            public double minAirScale() {
                AirField f = AirWorldEffects.INSTANCE.fieldIfPresent(world);
                // Any flame may stand in a gap: look at gaps a flame could open.
                return Math.min(0.15, f == null ? 1 : f.minFactor());
            }
        };
    }

    /**
     * March a straight path through blocks and sort it into air, conducting and dielectric parts.
     * {@code visit} (optional) receives each solid block crossed with the length inside it.
     */
    ArcMedium.Path walk(World world, double ax, double ay, double az, double bx, double by, double bz,
                        java.util.function.BiConsumer<BlockPos, Double> visit) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return ArcMedium.Path.air(0);
        int steps = Math.max(1, (int) Math.ceil(len / 0.03125));
        double h = len / steps;
        double air = 0, diel = 0, ohms = 0, airScaleSum = 0;
        boolean flam = false;
        AirField field = AirWorldEffects.INSTANCE.fieldIfPresent(world);
        if (field != null && field.isEmpty()) field = null;
        double ambient = field != null ? WireThermal.ambientAt(world, new BlockPos(ax, ay, az).toLong()) : 20;
        BlockPos last = null;
        ArcMedium.Material lastMat = null;
        double runLen = 0;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < steps; i++) {
            double t = (i + 0.5) / steps;
            double px = ax + dx * t, py = ay + dy * t, pz = az + dz * t;
            ArcMedium.Material m = materialAt(world, px, py, pz, mp);
            if (m == null) {
                air += h;
                double f = mp.getY() >= 0 && mp.getY() < world.getHeight() ? flameFactor(world, mp, px, py, pz) : 1;
                if (field != null) f *= field.breakdownFactor(px, py, pz, ambient);
                airScaleSum += f * h;
                continue;
            }
            boolean w = wet(world, mp) || m == ArcMedium.WATER || m == ArcMedium.SEA_WATER;
            if (m.conductive(w)) ohms += ArcMedium.pathOhms(m, h, w);
            else diel += ArcMedium.holdOff(m, h, w);
            flam |= m.flammable();
            if (visit != null) {
                if (last == null || !last.equals(mp)) {
                    if (last != null) visit.accept(last, runLen);
                    last = mp.toImmutable();
                    runLen = 0;
                }
                runLen += h;
            }
            lastMat = m;
        }
        if (visit != null && last != null) visit.accept(last, runLen);
        return new ArcMedium.Path(air, diel, ohms, diel > 5e7, flam, air > 1e-9 ? airScaleSum / air : 1);
    }

    /**
     * Breakdown factor of the air at a point because of an open flame right there: a flame is
     * ~1 800 K and full of ions (density ~0.16 of cold air, seeded avalanches), so a gap through a
     * flame flashes over at a small fraction of its cold hold-off. {@code mp} holds the point's block.
     */
    static double flameFactor(World world, BlockPos.MutableBlockPos mp, double x, double y, double z) {
        if (!world.isBlockLoaded(mp)) return 1;
        IBlockState st = world.getBlockState(mp);
        net.minecraft.block.Block b = st.getBlock();
        double ly = y - mp.getY();
        if (st.getMaterial() == Material.FIRE) return 0.15;
        if (b == Blocks.TORCH || b == Blocks.REDSTONE_TORCH) return ly > 0.55 && ly < 0.95 ? 0.2 : 1;
        if (b instanceof com.electrifiedded.archaiclib.haev.example.ree.BlockReeCandle c) {
            return c.flameFactor(st, x - mp.getX(), ly, z - mp.getZ());
        }
        if (b == Blocks.LIT_FURNACE || b == Blocks.MAGMA) return 0.7;
        return 1;
    }

    // ------------------------------------------------------------------ effects

    @Override
    public void apply(World world, Discharges.Result result, List<Live> live, double seconds) {
        if (!(world instanceof WorldServer ws)) return;
        feedAir(ws, result, seconds);
        // Spark cracks are played by the clients in step with each drawn bolt (delayed by distance).
        for (Discharges.Spark s : result.sparks()) sparkPathEffects(ws, s, 0.5 * 50e-12 * s.volts() * s.volts());
        for (Discharges.Arc a : result.arcs()) if (a.kind == Discharges.Kind.PULSED) pulseEffects(ws, a, seconds);
        for (Discharges.Arc a : result.started()) {
            if (a.kind == Discharges.Kind.CONTACT) {
                double[] p = a.path[a.path.length / 2];
                ws.playSound(null, p[0], p[1], p[2], ReeSounds.ZAP, SoundCategory.BLOCKS, 1.2f, 0.8f + rnd.nextFloat() * 0.3f);
            }
        }
        for (Discharges.Arc a : result.arcs()) if (a.kind == Discharges.Kind.ARC) arcEffects(ws, a, seconds);
        // Whoever could touch any of it at all; most of the time nobody.
        AxisAlignedBB all = null;
        for (Live l : live) {
            if (l.volts() <= 6) continue;
            Discharges.Exposed c = l.cell();
            AxisAlignedBB b = new AxisAlignedBB(c.x(), c.y(), c.z(), c.x(), c.y(), c.z());
            all = all == null ? b : all.union(b);
        }
        boolean someone = all != null && !ws.getEntitiesWithinAABB(EntityLivingBase.class, all.grow(6)).isEmpty();
        for (Live l : live) if (someone || l.inWater()) liveEffects(ws, l, seconds);
        ReeFxNetwork.sendDischarges(ws, result);
    }

    /**
     * What the discharges leave in the air: sparks and corona make ozone and ions (electron impact on
     * O2), a burning arc heats and ionises the gas along its column (why a Jacob ladder re-strikes so
     * easily in its own plume) and destroys the ozone there.
     */
    private static void feedAir(WorldServer ws, Discharges.Result result, double seconds) {
        boolean any = !result.sparks().isEmpty() || !result.arcs().isEmpty() || !result.corona().isEmpty();
        if (!any) return;
        AirField f = AirWorldEffects.INSTANCE.field(ws);
        for (Discharges.Spark s : result.sparks()) {
            double joules = 0.5 * 50e-12 * s.volts() * s.volts();
            spread(s.path(), (x, y, z, w) -> {
                f.addDischargeEnergy(x, y, z, joules * w);
                f.addIons(x, y, z, 2 * w * s.path().length);
                f.addHeat(x, y, z, joules * w * 0.5);
            });
        }
        for (Discharges.Arc a : result.arcs()) {
            switch (a.kind) {
                case PULSED -> {
                    double joules = a.rateHz * seconds * a.pulseJ;
                    spread(a.path, (x, y, z, w) -> {
                        f.addDischargeEnergy(x, y, z, joules * w);
                        f.addHeat(x, y, z, joules * w * 0.6);
                    });
                }
                case ARC -> {
                    double joules = a.powerW() * seconds;
                    double hot = Math.min(1500, 40 + Math.sqrt(Math.max(0, a.powerW())) * 6);
                    spread(a.path, (x, y, z, w) -> {
                        f.addHeat(x, y, z, joules * w * 0.4);
                        f.hold(x, y, z, hot * 0.25, 3);
                        f.addDischargeEnergy(x, y, z, joules * w * 0.01); // UV around the column
                    });
                }
                default -> {}
            }
        }
        for (Discharges.Corona c : result.corona()) {
            // Corona current ~ uA..mA at kV: ~0.05..1 W per glowing point.
            double w = 0.05 * Math.min(20, (c.strength() - 1) * (c.strength() + 1));
            f.addDischargeEnergy(c.x(), c.y(), c.z(), w * seconds);
            f.addIons(c.x(), c.y(), c.z(), 0.2 * (c.strength() - 1));
        }
    }

    private interface PathVisitor { void at(double x, double y, double z, double weight); }

    /** Visit a channel polyline's points with weights summing to 1. */
    private static void spread(double[][] path, PathVisitor v) {
        double w = 1.0 / path.length;
        for (double[] q : path) v.at(q[0], q[1], q[2], w);
    }

    /** A streamer through wood: chars it by the energy the pulse dumped along the path. */
    private void sparkPathEffects(WorldServer ws, Discharges.Spark s, double joules) {
        double[][] p = s.path();
        walk(ws, p[0][0], p[0][1], p[0][2], p[p.length - 1][0], p[p.length - 1][1], p[p.length - 1][2], (bp, len) -> {
            IBlockState st = ws.getBlockState(bp);
            if (st.getMaterial() == Material.WOOD) charBlock(ws, bp, joules * len * 4);
        });
    }

    /**
     * A spark train (multiplier, capacitor bank): every pulse dumps {@code pulseJ} into a thin channel.
     * It chars and lights what it crosses (a few joules ignite paper and dry leaves), and a body in its
     * path takes the pulses: painful from ~0.1 J, dangerous from tens of joules.
     */
    private void pulseEffects(WorldServer ws, Discharges.Arc a, double seconds) {
        int pulses = (int) Math.round(a.rateHz * seconds);
        if (pulses <= 0 || a.pulseJ <= 0) return;
        double total = a.pulseJ * pulses;
        double[][] path = a.path;
        walk(ws, path[0][0], path[0][1], path[0][2], path[path.length - 1][0], path[path.length - 1][1], path[path.length - 1][2],
                (bp, len) -> {
                    IBlockState st = ws.getBlockState(bp);
                    if (st.getMaterial() == Material.WOOD) charBlock(ws, bp, total * len * 2);
                });
        double igniteChance = Math.min(0.5, pulses * Math.max(0, a.pulseJ - 1.5) / 40.0);
        if (igniteChance > 0) {
            for (int i = 1; i < path.length - 1; i += 3) {
                BlockPos bp = new BlockPos(Math.floor(path[i][0]), Math.floor(path[i][1]), Math.floor(path[i][2]));
                if (!ws.isAirBlock(bp) || rnd.nextDouble() >= igniteChance / path.length * 3) continue;
                for (EnumFacing f : EnumFacing.VALUES) {
                    if (ws.getBlockState(bp.offset(f)).getBlock().isFlammable(ws, bp.offset(f), f.getOpposite())) {
                        ws.setBlockState(bp, Blocks.FIRE.getDefaultState());
                        break;
                    }
                }
            }
        }
        if (a.pulseJ < 0.05) return;
        AxisAlignedBB box = null;
        for (double[] q : path) {
            AxisAlignedBB b = new AxisAlignedBB(q[0], q[1], q[2], q[0], q[1], q[2]);
            box = box == null ? b : box.union(b);
        }
        for (Entity e : ws.getEntitiesWithinAABB(EntityLivingBase.class, box.grow(0.2))) {
            if (!nearPath(path, e.getEntityBoundingBox().grow(0.12))) continue;
            float dmg = (float) Math.min(40, 1 + 3 * Math.log10(1 + a.pulseJ * 10) * Math.min(4, pulses));
            e.attackEntityFrom(SHOCK, dmg);
            if (a.pulseJ > 1) e.motionY += 0.2;
        }
    }

    private void arcEffects(WorldServer ws, Discharges.Arc a, double seconds) {
        double p = a.powerW();
        double energy = p * seconds;
        double[][] path = a.path;
        // Heat along the channel: ignite flammables, char wood the channel touches, burn entities.
        double igniteChance = Math.min(0.85, p / 4000.0);
        for (int i = 1; i < path.length - 1; i += 2) {
            BlockPos bp = new BlockPos(Math.floor(path[i][0]), Math.floor(path[i][1]), Math.floor(path[i][2]));
            for (EnumFacing f : EnumFacing.VALUES) {
                BlockPos n = bp.offset(f);
                IBlockState st = ws.getBlockState(n);
                if (st.getMaterial() == Material.WOOD) charBlock(ws, n, energy / path.length);
                if (rnd.nextDouble() < igniteChance / path.length && ws.isAirBlock(bp)
                        && st.getBlock().isFlammable(ws, n, f.getOpposite())) {
                    ws.setBlockState(bp, Blocks.FIRE.getDefaultState());
                }
            }
        }
        // Roots on water flash it to steam.
        for (double[] r : new double[][]{path[0], path[path.length - 1]}) {
            BlockPos bp = new BlockPos(Math.floor(r[0]), Math.floor(r[1] - 0.02), Math.floor(r[2]));
            if (ws.getBlockState(bp).getMaterial() == Material.WATER && p > 200) {
                ReeFxNetwork.sendFx(ws, ReeFxNetwork.FX_STEAM, r[0], r[1], r[2], (float) Math.min(4, p / 2000), 1.5f);
            }
        }
        AxisAlignedBB box = null;
        for (double[] q : path) {
            AxisAlignedBB b = new AxisAlignedBB(q[0], q[1], q[2], q[0], q[1], q[2]);
            box = box == null ? b : box.union(b);
        }
        if (box == null) return;
        for (Entity e : ws.getEntitiesWithinAABB(EntityLivingBase.class, box.grow(0.15))) {
            if (!nearPath(path, e.getEntityBoundingBox().grow(0.08))) continue;
            e.setFire(3);
            e.attackEntityFrom(ARC, Math.max(2f, ArcPhysics.shockDamage(a.amps, seconds)));
        }
        // A fresh power arc releases its energy as a blast (arc flash) — once, not every window.
        if (a.age == 1 && energy > 2e5) {
            double[] m = path[path.length / 2];
            ws.newExplosion(null, m[0], m[1], m[2], (float) Math.min(6, Math.cbrt(energy / 1e5)), true, true);
        }
    }

    private static boolean nearPath(double[][] path, AxisAlignedBB bb) {
        for (double[] q : path) if (bb.contains(new net.minecraft.util.math.Vec3d(q[0], q[1], q[2]))) return true;
        return false;
    }

    /** Carbonise a wood block; fully charred wood conducts (a tracking path) and soon catches fire. */
    private void charBlock(WorldServer ws, BlockPos bp, double joules) {
        if (joules <= 0) return;
        long k = bp.toLong();
        double c = charring.getOrDefault(k, 0.0) + joules / CHAR_J;
        charring.put(k, Math.min(1.5, c));
        if (c >= 1 && rnd.nextInt(6) == 0) {
            for (EnumFacing f : EnumFacing.VALUES) {
                BlockPos n = bp.offset(f);
                if (ws.isAirBlock(n)) { ws.setBlockState(n, Blocks.FIRE.getDefaultState()); break; }
            }
        }
        if (charring.size() > 4096) charring.clear();
    }

    private void liveEffects(WorldServer ws, Live l, double seconds) {
        Discharges.Exposed c = l.cell();
        double v = l.volts();
        if (v > 25) {
            double r = ArcPhysics.ELECTRODE_RADIUS + 0.03;
            AxisAlignedBB touch = new AxisAlignedBB(c.x() - r, c.y() - r, c.z() - r, c.x() + r, c.y() + r, c.z() + r);
            for (EntityLivingBase e : ws.getEntitiesWithinAABB(EntityLivingBase.class, touch)) {
                double i = ArcPhysics.bodyCurrent(v, e.isWet(), e.isInWater());
                float dmg = ArcPhysics.shockDamage(i, seconds);
                if (dmg > 0) {
                    e.attackEntityFrom(SHOCK, dmg);
                    if (i > 0.03) e.motionY += 0.15; // muscle spasm throws the body off
                }
            }
        }
        if (l.inWater() && v > 6) {
            double w = l.leakAmps() * v;
            if (w > 300) ReeFxNetwork.sendFx(ws, ReeFxNetwork.FX_STEAM, c.x(), c.y() + 0.1, c.z(),
                    (float) Math.min(3, w / 3000), 1.2f);
            else if (w > 5 && rnd.nextInt(3) == 0) ReeFxNetwork.sendFx(ws, ReeFxNetwork.FX_FIZZ, c.x(), c.y(), c.z(),
                    (float) Math.min(1, w / 300), 0.8f);
            // Step voltage in the water: V(r) ≈ V·a/r around a small electrode.
            double a = ArcPhysics.ELECTRODE_RADIUS * 4;
            AxisAlignedBB pool = new AxisAlignedBB(c.x() - 5, c.y() - 3, c.z() - 5, c.x() + 5, c.y() + 3, c.z() + 5);
            for (EntityLivingBase e : ws.getEntitiesWithinAABB(EntityLivingBase.class, pool)) {
                if (!e.isInWater()) continue;
                double rr = Math.max(a * 2, e.getDistance(c.x(), c.y(), c.z()));
                double dv = v * a * (1 / rr - 1 / (rr + 0.6));
                double i = dv / ArcPhysics.bodyResistance(true, true) * 3;
                float dmg = ArcPhysics.shockDamage(i, seconds);
                if (dmg > 0) e.attackEntityFrom(SHOCK, dmg);
            }
        }
    }

    @Override
    public void spans(World world, List<SpanState> spans, double seconds) {
        if (!(world instanceof WorldServer ws)) return;
        List<WireSpan> hot = new ArrayList<>();
        List<Double> hotT = new ArrayList<>();
        for (SpanState st : spans) {
            WireSpan s = st.span();
            double t = st.tempC();
            if (t > 60) { hot.add(s); hotT.add(t); }
            if (st.molten()) {
                double[] m = s.pointAt(0.5);
                ws.playSound(null, m[0], m[1], m[2], ReeSounds.ZAP, SoundCategory.BLOCKS, 1.4f, 0.6f);
                ReeFxNetwork.sendFx(ws, ReeFxNetwork.FX_MOLTEN, m[0], m[1], m[2], (float) Math.min(3, s.lengthM()), 2.5f,
                        s.wireMaterial().color());
                ReeFxNetwork.sendFx(ws, ReeFxNetwork.FX_SMOKE, m[0], m[1], m[2], 1.2f, 4f);
                continue;
            }
            if (!s.bare() && t > INSULATION_BURN_C) {
                // The jacket burns off: a sooty flare, and the conductor is bare from now on.
                double[] m = s.pointAt(0.5);
                ReeFxNetwork.sendFx(ws, ReeFxNetwork.FX_FLAME, m[0], m[1], m[2], (float) Math.min(3, s.lengthM()), 3f);
                ReeFxNetwork.sendFx(ws, ReeFxNetwork.FX_SOOT, m[0], m[1], m[2], (float) Math.min(3, s.lengthM()), 6f);
                ws.playSound(null, m[0], m[1], m[2], net.minecraft.init.SoundEvents.BLOCK_FIRE_AMBIENT,
                        SoundCategory.BLOCKS, 1f, 1.2f);
                ReeWireManager.INSTANCE.replaceSpan(ws, s.withBare(true));
            }
        }
        if (!hot.isEmpty()) ReeFxNetwork.sendSpanHeat(ws, hot, hotT);
    }
}

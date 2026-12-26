package com.electrifiedded.archaiclib.haev.api.explosion;

import com.electrifiedded.archaiclib.haev.api.explosion.solver.PressureModel;
import com.electrifiedded.archaiclib.haev.api.explosion.solver.ShockwaveSolver;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.stream.IntStream;

/** Budgeted server-thread chunk capture followed by read-only, parallel section sampling. */
public final class ResistanceGrid {
    public final int cell, minX, minY, minZ, nx, ny, nz;
    public final double radius;
    public final PressureModel model;
    private final WorldServer world;
    private final ExplosionSpec spec;
    private final Vec3d center;
    final net.minecraft.world.Explosion explosion;
    private final int minChunkX, maxChunkX, minChunkZ, maxChunkZ;
    private int nextChunkX, nextChunkZ;
    private final Long2ObjectOpenHashMap<ExtendedBlockStorage[]> sections = new Long2ObjectOpenHashMap<>();
    private float[] resistanceByState;
    private int nextState;
    private boolean statesDone;
    private ShockwaveSolver solver;

    public ResistanceGrid(WorldServer world, Vec3d center, ExplosionSpec spec) {
        this.world = world; this.center = center; this.spec = spec; radius = spec.radius();
        explosion = new net.minecraft.world.Explosion(world, spec.source(), center.x, center.y, center.z,
                (float) radius, spec.fire(), spec.breakBlocks());
        cell = Math.max(1, (int) Math.ceil(radius / 96));
        minX = MathHelper.floor(center.x - radius); minZ = MathHelper.floor(center.z - radius);
        minY = Math.max(0, MathHelper.floor(center.y - radius));
        nx = (int) Math.ceil((MathHelper.floor(center.x + radius) - minX + 1.0) / cell);
        nz = (int) Math.ceil((MathHelper.floor(center.z + radius) - minZ + 1.0) / cell);
        ny = (int) Math.ceil((Math.min(255, MathHelper.floor(center.y + radius)) - minY + 1.0) / cell);
        model = PressureModel.of((float) (radius / cell), cell);
        minChunkX = minX >> 4; minChunkZ = minZ >> 4;
        maxChunkX = (minX + nx * cell - 1) >> 4; maxChunkZ = (minZ + nz * cell - 1) >> 4;
        nextChunkX = minChunkX; nextChunkZ = minChunkZ;
    }

    /** Resistance by block-state id, shared by all charges. Rebuilt only if the registry grows (late registration). */
    private static volatile float[] sharedTable;

    /** Only this method loads chunks or asks blocks for resistance; call on the server thread. */
    boolean capture(long deadline, int maxLoads) {
        if (!statesDone) {
            float[] table = sharedTable;
            if (resistanceByState == null) {
                int max = 0;
                for (IBlockState state : Block.BLOCK_STATE_IDS) max = Math.max(max, Block.BLOCK_STATE_IDS.get(state));
                if (table != null && table.length == max + 1) { resistanceByState = table; nextState = table.length; }
                else resistanceByState = new float[max + 1];
            }
            BlockPos pos = new BlockPos(center);
            while (nextState < resistanceByState.length && System.nanoTime() < deadline) {
                IBlockState state = Block.BLOCK_STATE_IDS.getByValue(nextState);
                if (state != null) {
                    float r = askResistance(state, pos);
                    resistanceByState[nextState] = Float.isNaN(r) ? ShockwaveSolver.WALL : Math.max(0, r);
                }
                nextState++;
            }
            statesDone = nextState == resistanceByState.length;
            if (!statesDone) return false;
            sharedTable = resistanceByState;
        }
        int loads = 0;
        while (nextChunkZ <= maxChunkZ && System.nanoTime() < deadline) {
            int cx = nextChunkX, cz = nextChunkZ;
            // Do not generate the corners of the bounding square.
            double dx = Math.max(Math.max(cx * 16 - center.x, center.x - (cx * 16 + 16)), 0);
            double dz = Math.max(Math.max(cz * 16 - center.z, center.z - (cz * 16 + 16)), 0);
            if (dx * dx + dz * dz <= radius * radius) {
                Chunk chunk = world.getChunkProvider().getLoadedChunk(cx, cz);
                if (chunk == null) {
                    if (loads >= maxLoads) return false;
                    chunk = world.getChunkProvider().provideChunk(cx, cz);
                    loads++;
                }
                // Copy references, not 4096 states per section. Workers may observe stale block values.
                sections.put(key(cx, cz), chunk.getBlockStorageArray().clone());
            }
            if (++nextChunkX > maxChunkX) { nextChunkX = minChunkX; nextChunkZ++; }
        }
        return nextChunkZ > maxChunkZ;
    }

    /**
     * Some mods read the world at {@code pos} and expect to find their own block there (Thermal Foundation's ore fluids
     * throw). One such block must not abort the whole charge: fall back to the position-less value.
     */
    private float askResistance(IBlockState state, BlockPos pos) {
        Block block = state.getBlock();
        try {
            return block.getExplosionResistance(world, pos, null, explosion);
        } catch (Exception error) {
            warnOnce(block, "getExplosionResistance", error);
        }
        try {
            return block.getExplosionResistance(null);
        } catch (Exception error) {
            warnOnce(block, "getExplosionResistance(Entity)", error);
            return ShockwaveSolver.WALL;
        }
    }

    private static final java.util.Set<String> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static void warnOnce(Object owner, String what, Exception error) {
        if (WARNED.add(owner + "#" + what))
            com.electrifiedded.archaiclib.haev.HaevModule.LOGGER.warn("Explosion: {} of {} threw, skipping", what, owner, error);
    }

    /** Runs entirely on the explosion pool after capture has finished. */
    void solve() {
        float[] resistance = new float[nx * ny * nz];
        IntStream.range(0, nx * nz).parallel().forEach(column -> {
            int gx = column % nx, gz = column / nx;
            int samples = Math.min(cell, 4);
            for (int gy = 0; gy < ny; gy++) {
                double sum = 0;
                int walls = 0, count = 0;
                for (int sy = 0; sy < samples; sy++) for (int sz = 0; sz < samples; sz++) for (int sx = 0; sx < samples; sx++) {
                    int x = minX + gx * cell + (2 * sx + 1) * cell / (2 * samples);
                    int y = minY + gy * cell + (2 * sy + 1) * cell / (2 * samples);
                    int z = minZ + gz * cell + (2 * sz + 1) * cell / (2 * samples);
                    float r = resistance(stateAt(x, y, z));
                    sum += r; if (r >= ShockwaveSolver.WALL) walls++;
                    count++;
                }
                resistance[gx + nx * (gz + nz * gy)] = walls * 2 > count ? ShockwaveSolver.WALL
                        : (float) Math.min(ShockwaveSolver.WALL - 1, sum / count);
            }
        });
        solver = new ShockwaveSolver(nx, ny, nz, resistance, model);
        solver.solve(gridX(center.x), gridY(center.y), gridZ(center.z), ExplosionThreads.POOL);
    }

    private IBlockState stateAt(int x, int y, int z) {
        if (y < 0 || y >= 256) return null;
        ExtendedBlockStorage[] array = sections.get(key(x >> 4, z >> 4));
        if (array == null) return null;
        ExtendedBlockStorage section = array[y >> 4];
        return section == Chunk.NULL_BLOCK_STORAGE || section.isEmpty() ? null : section.get(x & 15, y & 15, z & 15);
    }

    // Sample towards the source at block resolution even when the pressure grid is coarse.
    // Called only during planning: a destroyed wall still casts a shadow for this wave.
    boolean exposed(int x, int y, int z, float remaining) {
        double dx = center.x - x - .5, dy = center.y - y - .5, dz = center.z - z - .5;
        int steps = (int) Math.round(Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))));
        if (steps < 2) return true;
        dx /= steps; dy /= steps; dz /= steps;
        for (int i = 1; i < steps; i++) {
            IBlockState s = stateAt(MathHelper.floor(x + .5 + i * dx), MathHelper.floor(y + .5 + i * dy),
                    MathHelper.floor(z + .5 + i * dz));
            if (s == null || !s.getMaterial().isSolid() || !s.isFullCube()) continue;
            float r = resistance(s);
            // Ordinary terrain through vanilla stone is already accounted for by the solver.
            // Reserve the additional cover check for blocks stronger than stone.
            if (r <= 6f) continue;
            if (r >= ShockwaveSolver.WALL) return false;
            // Strong cover absorbs most of the remaining wave, but can be breached
            // near the centre. Each additional layer compounds the attenuation.
            remaining = remaining * .1f - r;
            if (remaining <= 0) return false;
        }
        return true;
    }

    public float resistance(IBlockState state) {
        if (state == null) return 0;
        // Air dominates every snapshot; skip the identity-map lookup for it.
        if (state.getMaterial() == net.minecraft.block.material.Material.AIR || state.getMaterial().isLiquid()
                || state.getBlock() instanceof net.minecraftforge.fluids.IFluidBlock) return 0;
        int id = Block.BLOCK_STATE_IDS.get(state);
        return id >= 0 && id < resistanceByState.length ? resistanceByState[id] : ShockwaveSolver.WALL;
    }
    private int gridX(double x) { return MathHelper.floor((x - minX) / cell); }
    private int gridY(double y) { return MathHelper.floor((y - minY) / cell); }
    private int gridZ(double z) { return MathHelper.floor((z - minZ) / cell); }
    public int index(double x, double y, double z) {
        int gx = gridX(x), gy = gridY(y), gz = gridZ(z);
        return gx < 0 || gy < 0 || gz < 0 || gx >= nx || gy >= ny || gz >= nz ? -1 : gx + nx * (gz + nz * gy);
    }
    public float pressure(double x, double y, double z) {
        int i = index(x, y, z); return i < 0 ? 0 : solver.pressure(i);
    }
    /** Seconds, with the solver's effective path length slowing the front behind obstacles. */
    public double arrival(double x, double y, double z) {
        int i = index(x, y, z); return i < 0 ? Double.POSITIVE_INFINITY : solver.cost(i) * cell / 343.0;
    }
    Map<Long, ExtendedBlockStorage[]> sections() { return sections; }
    static long key(int x, int z) { return (long) x << 32 | (z & 0xffffffffL); }
}

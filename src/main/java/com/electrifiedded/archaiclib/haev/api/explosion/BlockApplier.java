package com.electrifiedded.archaiclib.haev.api.explosion;

import com.electrifiedded.archaiclib.haev.api.explosion.solver.ShockwaveSolver;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.network.play.server.SPacketChunkData;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Section-oriented direct edits on the server.
 *
 * <p>Edits become visible at once: every chunk touched in a tick gets its height/sky map regenerated (cheap, column-wise)
 * and is resent at the end of that tick. Only the cut surface that cannot see the sky, and cells near block light, are then
 * handed to vanilla's light propagation, in the leftover budget; a chunk is resent once more when its relight finishes.
 */
public final class BlockApplier {
    private record Section(int cx, int sy, int cz, double arrival, BitSet targets) {}
    private final PriorityQueue<Section> pending = new PriorityQueue<>(Comparator.comparingDouble(Section::arrival));
    /** Cut-surface cells (chunk-local x + 16 * (z + 16 * y)) still waiting for a light check. */
    private final Map<Long, BitSet> lighting = new LinkedHashMap<>();
    /** Chunks edited this tick; regenerated and resent at the end of the tick. */
    private final Set<Long> touched = new LinkedHashSet<>();
    private final ResistanceGrid grid;
    /** Blocks removed or handed to their own explosion hook, for the completion log line. */
    int broken;
    private final Vec3d center;
    private final ExplosionSpec spec;
    private final long seed;
    private final double radiusSq;
    // Runs of identical states are the norm; avoid the identity-map lookup for each block.
    private IBlockState lastState;
    private float lastResistance;

    BlockApplier(ResistanceGrid grid, Vec3d center, ExplosionSpec spec, long seed) {
        this.grid = grid; this.center = center; this.spec = spec; this.seed = seed;
        radiusSq = grid.radius * grid.radius;
    }

    /** Worker-side planning: each section is queued at the earliest arrival among its breaking blocks. */
    void prepare() {
        if (!spec.breakBlocks()) return;
        List<Map.Entry<Long, ExtendedBlockStorage[]>> chunks = new ArrayList<>(grid.sections().entrySet());
        List<Section> found = chunks.parallelStream().flatMap(entry -> {
            int cx = (int) (entry.getKey() >> 32), cz = (int) (long) entry.getKey();
            ExtendedBlockStorage[] array = entry.getValue();
            List<Section> out = new ArrayList<>(4);
            Cache cache = new Cache();
            for (int sy = 0; sy < array.length; sy++) {
                ExtendedBlockStorage section = array[sy];
                if (section == Chunk.NULL_BLOCK_STORAGE || section.isEmpty()) continue;
                if (!sectionInRange(cx, sy, cz)) continue;
                double arrival = Double.POSITIVE_INFINITY;
                BitSet targets = new BitSet(4096);
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    int wx = cx * 16 + x, wy = sy * 16 + y, wz = cz * 16 + z;
                    if (breaks(cache, section.get(x, y, z), wx, wy, wz)) {
                        targets.set(x + 16 * (z + 16 * y));
                        arrival = Math.min(arrival, arrivalTick(wx, wy, wz));
                    }
                }
                if (Double.isFinite(arrival)) out.add(new Section(cx, sy, cz, arrival, targets));
            }
            return out.stream();
        }).toList();
        pending.addAll(found);
    }

    private boolean sectionInRange(int cx, int sy, int cz) {
        double dx = Math.max(Math.max(cx * 16 - center.x, center.x - (cx * 16 + 16)), 0);
        double dy = Math.max(Math.max(sy * 16 - center.y, center.y - (sy * 16 + 16)), 0);
        double dz = Math.max(Math.max(cz * 16 - center.z, center.z - (cz * 16 + 16)), 0);
        return dx * dx + dy * dy + dz * dz <= radiusSq;
    }

    /** Per-thread last-state cache for the workers. */
    private static final class Cache { IBlockState state; float resistance; }

    private boolean breaks(Cache cache, IBlockState state, int x, int y, int z) {
        if (state.getMaterial() == Material.AIR) return false;
        double dx = x + 0.5 - center.x, dy = y + 0.5 - center.y, dz = z + 0.5 - center.z;
        if (dx * dx + dy * dy + dz * dz > radiusSq) return false;
        if (state != cache.state) { cache.state = state; cache.resistance = grid.resistance(state); }
        float resistance = cache.resistance;
        if (resistance >= ShockwaveSolver.WALL) return false;
        float remaining = grid.pressure(x, y, z) - resistance;
        return remaining > 0 && grid.exposed(x, y, z, remaining);
    }

    private boolean breaks(IBlockState state, int x, int y, int z) {
        if (state.getMaterial() == Material.AIR) return false;
        double dx = x + 0.5 - center.x, dy = y + 0.5 - center.y, dz = z + 0.5 - center.z;
        if (dx * dx + dy * dy + dz * dz > radiusSq) return false;
        if (state != lastState) { lastState = state; lastResistance = grid.resistance(state); }
        return lastResistance < ShockwaveSolver.WALL && grid.pressure(x, y, z) > lastResistance;
    }

    private double arrivalTick(int x, int y, int z) { return Math.ceil(grid.arrival(x, y, z) * 20) / 20; }

    /** Stop edits, but finish publishing edits already made before releasing the job. */
    boolean cancel(WorldServer world, long deadline) {
        pending.clear();
        return tick(world, 0, deadline);
    }

    boolean tick(WorldServer world, double elapsed, long deadline) {
        int updates = 3;
        while (!pending.isEmpty() && pending.peek().arrival <= elapsed && touched.size() < updates && System.nanoTime() < deadline) {
            Section next = pending.remove();
            Chunk chunk = world.getChunkProvider().getLoadedChunk(next.cx, next.cz);
            if (chunk == null) continue; // Never regenerate a chunk that was unloaded during the solve.
            // Merge overdue fronts into one section edit and one client rebuild.
            double following = apply(world, chunk, next.sy, elapsed, next.targets);
            if (Double.isFinite(following)) pending.add(new Section(next.cx, next.sy, next.cz, following, next.targets));
        }
        // Publish this tick's edits immediately, whatever the budget: players see the crater as the wave arrives.
        for (long key : touched) {
            Chunk chunk = world.getChunkProvider().getLoadedChunk((int) (key >> 32), (int) key);
            if (chunk == null) continue;
            chunk.generateSkylightMap();
            send(world, chunk);
        }
        updates -= touched.size();
        touched.clear();
        // Side-lit cut surfaces are cosmetic; they get whatever time is left.
        while (!lighting.isEmpty() && updates-- > 0 && System.nanoTime() < deadline) {
            long key = lighting.keySet().iterator().next();
            Chunk chunk = world.getChunkProvider().getLoadedChunk((int) (key >> 32), (int) key);
            if (chunk == null || relight(world, chunk, lighting.get(key), deadline)) lighting.remove(key);
        }
        return pending.isEmpty() && lighting.isEmpty() && touched.isEmpty();
    }

    // Forge's default onBlockExploded also dispatches the vanilla destruction hook (MCP/SRG).
    private static final ClassValue<Boolean> CUSTOM_EXPLOSION = new ClassValue<Boolean>() {
        @Override protected Boolean computeValue(Class<?> type) {
            for (String name : new String[]{"onBlockExploded", "onBlockDestroyedByExplosion", "func_180652_a"}) {
                try {
                    if (type.getMethod(name, net.minecraft.world.World.class, BlockPos.class,
                            net.minecraft.world.Explosion.class).getDeclaringClass() != net.minecraft.block.Block.class)
                        return true;
                } catch (NoSuchMethodException ignored) { /* alternate mapping */ }
            }
            return false;
        }
    };

    private double apply(WorldServer world, Chunk chunk, int sy, double elapsed, BitSet targets) {
        ExtendedBlockStorage section = chunk.getBlockStorageArray()[sy];
        if (section == Chunk.NULL_BLOCK_STORAGE || section.isEmpty()) return Double.POSITIVE_INFINITY;
        boolean[] remove = new boolean[4096];
        boolean whole = true;
        int count = 0, emitters = 0;
        double following = Double.POSITIVE_INFINITY;
        int baseX = chunk.x * 16, baseY = sy * 16, baseZ = chunk.z * 16;
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            IBlockState state = section.get(x, y, z);
            if (state.getMaterial() == Material.AIR) continue;
            int wx = baseX + x, wy = baseY + y, wz = baseZ + z;
            if (!targets.get(x + 16 * (z + 16 * y)) || !breaks(state, wx, wy, wz)) { whole = false; continue; }
            double arrival = grid.arrival(wx, wy, wz);
            if (arrival <= elapsed) {
                if (state.getBlock() instanceof net.minecraft.block.BlockTNT || CUSTOM_EXPLOSION.get(state.getBlock().getClass())) {
                    // Let the block own removal while its state and tile entity are still available.
                    whole = false;
                    targets.clear(x + 16 * (z + 16 * y));
                    broken++;
                    try {
                        state.getBlock().onBlockExploded(world, new BlockPos(wx, wy, wz), grid.explosion);
                    } catch (Exception error) {
                        ResistanceGrid.warnOnce(state.getBlock(), "onBlockExploded", error);
                    }
                    continue;
                }
                remove[x + 16 * (z + 16 * y)] = true;
                count++;
                if (state.getLightValue() > 0) emitters++;
            } else {
                whole = false;
                following = Math.min(following, Math.ceil(arrival * 20) / 20);
            }
        }
        if (count == 0) return following;
        broken += count;
        long key = ResistanceGrid.key(chunk.x, chunk.z);
        touched.add(key);
        BitSet cut = lighting.computeIfAbsent(key, ignored -> new BitSet(65536));
        for (int i = 0; i < 4096; i++) if (remove[i]) {
            int x = i & 15, y = i >> 8, z = (i >> 4) & 15;
            boolean boundary = x == 0 || x == 15 || y == 0 || y == 15 || z == 0 || z == 15
                    || !remove[i - 1] || !remove[i + 1] || !remove[i - 16] || !remove[i + 16]
                    || !remove[i - 256] || !remove[i + 256];
            if (boundary || (emitters > 0 && section.get(x, y, z).getLightValue() > 0))
                cut.set(x + 16 * (z + 16 * (baseY + y)));
        }
        // Tile entities: the map is authoritative (it also holds orphans whose state no longer reports one).
        List<BlockPos> tiles = null;
        for (BlockPos pos : chunk.getTileEntityMap().keySet()) {
            if (pos.getY() >> 4 == sy && remove[(pos.getX() & 15) + 16 * ((pos.getZ() & 15) + 16 * (pos.getY() & 15))]) {
                if (tiles == null) tiles = new ArrayList<>();
                tiles.add(pos);
            }
        }
        if (tiles != null) for (BlockPos pos : tiles) { world.removeTileEntity(pos); chunk.removeTileEntity(pos); }
        if (whole) chunk.getBlockStorageArray()[sy] = Chunk.NULL_BLOCK_STORAGE;
        else {
            IBlockState air = Blocks.AIR.getDefaultState();
            for (int i = 0; i < 4096; i++) if (remove[i]) section.set(i & 15, i >> 8, (i >> 4) & 15, air);
        }
        chunk.markDirty();
        if (spec.fire()) ignite(world, chunk, sy, remove);
        return following;
    }

    /** Scattered fires on the outer part of the crater floor (where the thermal pulse outlasts the blast). */
    private void ignite(WorldServer world, Chunk chunk, int sy, boolean[] remove) {
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            long hash = seed ^ (chunk.x * 16L + x) * 341873128712L ^ (chunk.z * 16L + z) * 132897987541L;
            if ((hash & 15) != 0) continue;
            for (int y = 0; y < 16; y++) {
                if (!remove[x + 16 * (z + 16 * y)]) continue;
                BlockPos pos = new BlockPos(chunk.x * 16 + x, sy * 16 + y, chunk.z * 16 + z);
                double distance = pos.distanceSq(center.x, center.y, center.z);
                if (distance > radiusSq * 0.36 && world.isAirBlock(pos) && Blocks.FIRE.canPlaceBlockAt(world, pos))
                    world.setBlockState(pos, Blocks.FIRE.getDefaultState(), 2);
                break;
            }
        }
    }

    /**
     * Sky light down open columns was already restored by {@code generateSkylightMap}. Only cut cells under cover need
     * sideways sky propagation, and only cells next to block light need a block-light check.
     */
    private boolean relight(WorldServer world, Chunk chunk, BitSet cut, long deadline) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
        boolean changed = false;
        for (int i = cut.nextSetBit(0); i >= 0; i = cut.nextSetBit(i + 1)) {
            if (System.nanoTime() >= deadline) {
                if (changed) send(world, chunk);
                return false;
            }
            cut.clear(i);
            pos.setPos(chunk.x * 16 + (i & 15), i >> 8, chunk.z * 16 + ((i >> 4) & 15));
            if (!chunk.canSeeSky(pos)) { world.checkLightFor(EnumSkyBlock.SKY, pos); changed = true; }
            boolean lit = chunk.getLightFor(EnumSkyBlock.BLOCK, pos) > 0;
            for (int f = 0; f < 6 && !lit; f++) {
                near.setPos(pos).move(EnumFacing.VALUES[f]);
                lit = near.getY() >= 0 && near.getY() < 256 && world.getLightFor(EnumSkyBlock.BLOCK, near) > 1;
            }
            if (lit) { world.checkLightFor(EnumSkyBlock.BLOCK, pos); changed = true; }
        }
        if (changed) send(world, chunk);
        return true;
    }

    private static void send(WorldServer world, Chunk chunk) {
        PlayerChunkMapEntry watchers = world.getPlayerChunkMap().getEntry(chunk.x, chunk.z);
        // Full-chunk form: a partial packet cannot tell the client that a section became empty.
        if (watchers != null) watchers.sendPacket(new SPacketChunkData(chunk, 0xFFFF));
    }
}

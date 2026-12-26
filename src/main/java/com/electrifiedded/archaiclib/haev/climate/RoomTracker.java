package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.api.climate.RoomModel;
import com.electrifiedded.archaiclib.haev.api.climate.RoomScanner;
import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.BlockWall;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds and simulates enclosed rooms around players. Each room is one lumped thermal node
 * ({@link RoomModel}); its temperature replaces the outside air for every position inside it.
 *
 * <p>Pipeline: a block snapshot is taken on the server thread ({@link RoomScanner.Snapshot}, plain
 * arrays), the flood fill runs on a worker thread (if {@code rooms.async}), and the result is applied
 * back on the server thread in {@link #tick}. Rooms are rescanned only when a block inside or on their
 * boundary changes (an {@link IWorldEventListener} sees every {@code setBlockState}, including doors
 * that don't notify neighbours), never on a timer. Failed scans (outdoors) are remembered so standing
 * in a field doesn't rescan every second.
 *
 * <p>All state is touched on the server thread only; workers see only immutable snapshots.
 */
public final class RoomTracker {

    public static final RoomTracker INSTANCE = new RoomTracker();

    /** Ticks between scan attempts per player. */
    private static final int SCAN_INTERVAL = 20;
    /** Ticks between thermal steps of all rooms. */
    private static final int STEP_INTERVAL = 20;
    /** A failed (outdoor) scan is retried after this long even without block changes. */
    private static final int FAIL_RETRY = 200;
    /** Rooms with no player within {@link #KEEP_RADIUS} for this long are forgotten. */
    private static final int EVICT_TICKS = 12000;
    private static final int KEEP_RADIUS = 64;
    /** Minimum ticks between rescans of the same room (redstone contraptions next to a wall). */
    private static final int MIN_RESCAN = 10;
    private static final int MAX_ROOMS = 256;
    private static final int MAX_SNAPSHOT_RADIUS = 32;

    private static volatile ExecutorService executor;

    /** One tracked room. */
    private static final class Room {
        RoomScanner.Result geo;
        int minX, minY, minZ, maxX, maxY, maxZ;
        double tempC;
        long lastStep, lastSeen, lastScan;
        boolean dirty;
        boolean scanning;

        boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ
                    && geo.contains(x, y, z);
        }

        boolean nearBox(int x, int y, int z) {
            return x >= minX - 1 && x <= maxX + 1 && y >= minY - 1 && y <= maxY + 1
                    && z >= minZ - 1 && z <= maxZ + 1;
        }

        BlockPos anchorPos() {
            int[] a = geo.anchor();
            return new BlockPos(a[0], a[1], a[2]);
        }
    }

    /** A scan in flight; {@code stale} is set if a block in its box changes meanwhile. */
    private static final class Pending {
        final CompletableFuture<RoomScanner.Result> future;
        final RoomScanner.Snapshot box;
        final Room rescanOf;
        final UUID player;
        final long started;
        volatile boolean stale;

        Pending(CompletableFuture<RoomScanner.Result> f, RoomScanner.Snapshot box, Room rescanOf, UUID player,
                long started) {
            this.future = f; this.box = box; this.rescanOf = rescanOf; this.player = player; this.started = started;
        }

        boolean inBox(int x, int y, int z) {
            return x >= box.ox && y >= box.oy && z >= box.oz
                    && x < box.ox + box.sx && y < box.oy + box.sy && z < box.oz + box.sz;
        }
    }

    /** Per-player scan bookkeeping. */
    private static final class PlayerScan {
        long nextScan;
        boolean pending;
        /** Last outdoor result: origin and when; invalidated by a nearby block change. */
        BlockPos failPos;
        long failTick;
        boolean failDirty;
    }

    private static final class DimState implements IWorldEventListener {
        final World world;
        final List<Room> rooms = new ArrayList<>();
        final List<Pending> pending = new ArrayList<>();
        final Map<UUID, PlayerScan> players = new HashMap<>();

        DimState(World world) { this.world = world; }

        void blockChanged(int x, int y, int z) {
            for (int i = 0, n = rooms.size(); i < n; i++) {
                Room r = rooms.get(i);
                if (r.nearBox(x, y, z)) r.dirty = true;
            }
            for (int i = 0, n = pending.size(); i < n; i++) {
                Pending p = pending.get(i);
                if (p.inBox(x, y, z)) p.stale = true;
            }
            if (players.isEmpty()) return;
            int r = ClimateConfig.rooms.scanRadius;
            for (PlayerScan ps : players.values()) {
                BlockPos f = ps.failPos;
                if (f != null && Math.abs(f.getX() - x) <= r && Math.abs(f.getY() - y) <= r
                        && Math.abs(f.getZ() - z) <= r) {
                    ps.failDirty = true;
                }
            }
        }

        @Override
        public void notifyBlockUpdate(World world, BlockPos pos, IBlockState oldState, IBlockState newState,
                                      int flags) {
            if (oldState != newState) blockChanged(pos.getX(), pos.getY(), pos.getZ());
        }

        @Override public void notifyLightSet(BlockPos pos) {}
        @Override public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {}
        @Override public void playSoundToAllNearExcept(EntityPlayer player, SoundEvent sound, SoundCategory category,
                                                       double x, double y, double z, float volume, float pitch) {}
        @Override public void playRecord(SoundEvent sound, BlockPos pos) {}
        @Override public void spawnParticle(int id, boolean ignoreRange, double x, double y, double z,
                                            double xs, double ys, double zs, int... params) {}
        @Override public void spawnParticle(int id, boolean ignoreRange, boolean minimise, double x, double y,
                                            double z, double xs, double ys, double zs, int... params) {}
        @Override public void onEntityAdded(Entity entity) {}
        @Override public void onEntityRemoved(Entity entity) {}
        @Override public void broadcastSound(int id, BlockPos pos, int data) {}
        @Override public void playEvent(EntityPlayer player, int type, BlockPos pos, int data) {}
        @Override public void sendBlockBreakProgress(int breakerId, BlockPos pos, int progress) {}
    }

    private final Map<Integer, DimState> dims = new HashMap<>();

    private RoomTracker() {}

    // ------------------------------------------------------------------ lifecycle

    /** Start tracking a (server) world: registers the block-change listener. */
    public void attach(World world) {
        if (world.isRemote) return;
        int dim = world.provider.getDimension();
        if (dims.containsKey(dim)) return;
        DimState d = new DimState(world);
        dims.put(dim, d);
        world.addEventListener(d);
    }

    /** Stop tracking a world (unload). Room temperatures are transient and simply dropped. */
    public void detach(World world) {
        DimState d = dims.remove(world.provider.getDimension());
        if (d == null) return;
        world.removeEventListener(d);
        for (Pending p : d.pending) p.future.cancel(false);
    }

    /** Forget everything and unhook from all worlds (server stop / system disabled). */
    public void clear() {
        for (DimState d : dims.values()) {
            d.world.removeEventListener(d);
            for (Pending p : d.pending) p.future.cancel(false);
        }
        dims.clear();
        ExecutorService e = executor;
        executor = null;
        if (e != null) e.shutdownNow();
    }

    /** Explicit invalidation hook (e.g. from block events of other mods). */
    public void onBlockChanged(World world, BlockPos pos) {
        DimState d = dims.get(world.provider.getDimension());
        if (d != null) d.blockChanged(pos.getX(), pos.getY(), pos.getZ());
    }

    // ------------------------------------------------------------------ queries

    /** Temperature (°C) of the tracked room containing {@code pos}, or null. Cheap when no rooms. */
    public Double roomTemperatureAt(World world, BlockPos pos) {
        if (world.isRemote) return null;
        DimState d = dims.get(world.provider.getDimension());
        if (d == null || d.rooms.isEmpty()) return null;
        Room r = roomAt(d, pos.getX(), pos.getY(), pos.getZ());
        return r == null ? null : r.tempC;
    }

    /** Thermal description of the room at {@code pos} (debugger), or null. */
    public RoomScanner.Result roomAt(World world, BlockPos pos) {
        DimState d = dims.get(world.provider.getDimension());
        if (d == null) return null;
        Room r = roomAt(d, pos.getX(), pos.getY(), pos.getZ());
        return r == null ? null : r.geo;
    }

    /** Force a room temperature (command / debugger). Returns false if {@code pos} is not in a room. */
    public boolean setRoomTemperature(World world, BlockPos pos, double tempC) {
        DimState d = dims.get(world.provider.getDimension());
        if (d == null) return false;
        Room r = roomAt(d, pos.getX(), pos.getY(), pos.getZ());
        if (r == null) return false;
        r.tempC = tempC;
        return true;
    }

    public int roomCount(World world) {
        DimState d = dims.get(world.provider.getDimension());
        return d == null ? 0 : d.rooms.size();
    }

    private static Room roomAt(DimState d, int x, int y, int z) {
        for (int i = 0, n = d.rooms.size(); i < n; i++) {
            Room r = d.rooms.get(i);
            if (r.contains(x, y, z)) return r;
        }
        return null;
    }

    // ------------------------------------------------------------------ tick

    /** Call once per server world tick (END phase). */
    public void tick(World world) {
        if (world.isRemote || !ClimateConfig.modules.rooms) return;
        DimState d = dims.get(world.provider.getDimension());
        if (d == null) {
            attach(world);
            d = dims.get(world.provider.getDimension());
        }
        long now = world.getTotalWorldTime();
        applyFinished(world, d, now);
        schedulePlayerScans(world, d, now);
        scheduleDirtyRooms(world, d, now);
        if (now % STEP_INTERVAL == 0) stepRooms(world, d, now);
    }

    private void schedulePlayerScans(World world, DimState d, long now) {
        int radius = ClimateConfig.rooms.scanRadius;
        for (EntityPlayer p : world.playerEntities) {
            if (p.isSpectator()) continue;
            PlayerScan ps = d.players.computeIfAbsent(p.getUniqueID(), u -> new PlayerScan());
            if (ps.pending || now < ps.nextScan) continue;
            ps.nextScan = now + SCAN_INTERVAL;
            BlockPos pos = new BlockPos(p.posX, p.posY + 0.2, p.posZ);
            Room known = roomAt(d, pos.getX(), pos.getY(), pos.getZ());
            if (known != null) continue; // dirty rooms are handled by scheduleDirtyRooms
            if (ps.failPos != null && !ps.failDirty && now - ps.failTick < FAIL_RETRY
                    && ps.failPos.distanceSq(pos) <= 4) {
                continue; // still outdoors where we last looked
            }
            if (d.rooms.size() >= MAX_ROOMS) continue;
            submit(world, d, pos, radius, null, p.getUniqueID(), now);
            ps.pending = true;
        }
        // Drop bookkeeping of players who left the dimension.
        if (d.players.size() > world.playerEntities.size()) {
            d.players.keySet().removeIf(u -> world.getPlayerEntityByUUID(u) == null);
        }
    }

    private void scheduleDirtyRooms(World world, DimState d, long now) {
        for (Room r : d.rooms) {
            if (!r.dirty || r.scanning || now - r.lastScan < MIN_RESCAN) continue;
            int cx = (r.minX + r.maxX) >> 1, cy = (r.minY + r.maxY) >> 1, cz = (r.minZ + r.maxZ) >> 1;
            int half = Math.max(Math.max(r.maxX - r.minX, r.maxY - r.minY), r.maxZ - r.minZ) / 2 + 3;
            int radius = Math.min(MAX_SNAPSHOT_RADIUS, Math.max(ClimateConfig.rooms.scanRadius, half));
            r.scanning = true;
            r.dirty = false;
            r.lastScan = now;
            // Seed from the anchor (an air cell of the old room) but box around the room's centre.
            submitAt(world, d, new BlockPos(cx, cy, cz), r.anchorPos(), radius, r, null, now);
        }
    }

    private void submit(World world, DimState d, BlockPos seed, int radius, Room rescanOf, UUID player, long now) {
        submitAt(world, d, seed, seed, radius, rescanOf, player, now);
    }

    private void submitAt(World world, DimState d, BlockPos centre, BlockPos seed, int radius, Room rescanOf,
                          UUID player, long now) {
        RoomScanner.Snapshot snap = snapshot(world, centre, radius);
        int maxVol = ClimateConfig.rooms.maxVolume;
        double opening = ClimateConfig.rooms.openingConductance;
        double skin = ClimateConfig.rooms.wallSkinCapacity;
        int sx = seed.getX(), sy = seed.getY(), sz = seed.getZ();
        // Occupant heat is added live in stepRooms, not baked into the geometry.
        java.util.function.Supplier<RoomScanner.Result> job =
                () -> RoomScanner.scan(snap, sx, sy, sz, maxVol, opening, skin, 0);
        CompletableFuture<RoomScanner.Result> f;
        if (ClimateConfig.rooms.async) {
            f = CompletableFuture.supplyAsync(job, executor());
        } else {
            f = CompletableFuture.completedFuture(job.get());
        }
        d.pending.add(new Pending(f, snap, rescanOf, player, now));
    }

    private static ExecutorService executor() {
        ExecutorService e = executor;
        if (e == null) {
            synchronized (RoomTracker.class) {
                if (executor == null) {
                    executor = Executors.newSingleThreadExecutor(r -> {
                        Thread t = new Thread(r, "HaEv-Climate-Rooms");
                        t.setDaemon(true);
                        t.setPriority(Thread.NORM_PRIORITY - 1);
                        return t;
                    });
                }
                e = executor;
            }
        }
        return e;
    }

    private void applyFinished(World world, DimState d, long now) {
        if (d.pending.isEmpty()) return;
        Iterator<Pending> it = d.pending.iterator();
        List<Pending> done = new ArrayList<>();
        while (it.hasNext()) {
            Pending p = it.next();
            if (p.future.isDone()) {
                it.remove();
                done.add(p);
            }
        }
        for (Pending p : done) {
            RoomScanner.Result res;
            try {
                res = p.future.getNow(null);
            } catch (RuntimeException ex) {
                res = null;
            }
            PlayerScan ps = p.player == null ? null : d.players.get(p.player);
            if (ps != null) ps.pending = false;
            if (p.rescanOf != null) p.rescanOf.scanning = false;

            if (res == null || !res.enclosed()) {
                if (p.rescanOf != null) d.rooms.remove(p.rescanOf); // the house was opened up
                if (ps != null && res != null) {
                    int[] o = {p.box.ox + p.box.sx / 2, p.box.oy + p.box.sy / 2, p.box.oz + p.box.sz / 2};
                    ps.failPos = new BlockPos(o[0], o[1], o[2]);
                    ps.failTick = now;
                    ps.failDirty = p.stale;
                }
                continue;
            }
            if (ps != null) ps.failPos = null;
            Room room = merge(world, d, res, p.rescanOf, now);
            if (p.stale) room.dirty = true; // something changed while we were scanning
        }
    }

    /** Insert {@code res}, merging any rooms it overlaps (heat-capacity weighted temperature). */
    private Room merge(World world, DimState d, RoomScanner.Result res, Room previous, long now) {
        Room room = new Room();
        room.geo = res;
        bounds(room);
        double heat = 0, cap = 0;
        Iterator<Room> it = d.rooms.iterator();
        while (it.hasNext()) {
            Room old = it.next();
            if (old != previous && !overlaps(old, room)) continue;
            if (old == previous || sharesCell(old, room)) {
                double c = old.geo.thermal().capacity();
                heat += old.tempC * c;
                cap += c;
                room.lastStep = Math.max(room.lastStep, old.lastStep);
                it.remove();
            }
        }
        if (cap > 0) {
            room.tempC = heat / cap;
        } else {
            room.tempC = ClimateService.INSTANCE.sample(world, room.anchorPos()).baseAir();
            room.lastStep = now;
        }
        room.lastSeen = now;
        room.lastScan = now;
        d.rooms.add(room);
        return room;
    }

    private static void bounds(Room r) {
        RoomScanner.Snapshot s = r.geo.snapshot();
        BitSet cells = r.geo.cells();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = cells.nextSetBit(0); i >= 0; i = cells.nextSetBit(i + 1)) {
            int z = i % s.sz, y = (i / s.sz) % s.sy, x = i / (s.sz * s.sy);
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
            minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        r.minX = minX + s.ox; r.maxX = maxX + s.ox;
        r.minY = minY + s.oy; r.maxY = maxY + s.oy;
        r.minZ = minZ + s.oz; r.maxZ = maxZ + s.oz;
    }

    private static boolean overlaps(Room a, Room b) {
        return a.minX <= b.maxX && b.minX <= a.maxX && a.minY <= b.maxY && b.minY <= a.maxY
                && a.minZ <= b.maxZ && b.minZ <= a.maxZ;
    }

    /** Whether the rooms share at least one air cell (cheap: walk the smaller one). */
    private static boolean sharesCell(Room a, Room b) {
        Room small = a.geo.volume() <= b.geo.volume() ? a : b;
        Room big = small == a ? b : a;
        RoomScanner.Snapshot s = small.geo.snapshot();
        BitSet cells = small.geo.cells();
        for (int i = cells.nextSetBit(0); i >= 0; i = cells.nextSetBit(i + 1)) {
            int z = i % s.sz, y = (i / s.sz) % s.sy, x = i / (s.sz * s.sy);
            if (big.contains(x + s.ox, y + s.oy, z + s.oz)) return true;
        }
        return false;
    }

    private void stepRooms(World world, DimState d, long now) {
        if (d.rooms.isEmpty()) return;
        double secPerTick = ClimateConfig.time.gameSecondsPerTick;
        double bodyW = ClimateConfig.rooms.bodyHeatWatts;
        long keepSq = (long) KEEP_RADIUS * KEEP_RADIUS;
        Iterator<Room> it = d.rooms.iterator();
        while (it.hasNext()) {
            Room r = it.next();
            BlockPos a = r.anchorPos();
            if (!world.isBlockLoaded(a)) { it.remove(); continue; }
            int occupants = 0;
            boolean near = false;
            for (EntityPlayer p : world.playerEntities) {
                if (p.getDistanceSq(a) <= keepSq) near = true;
                if (r.contains((int) Math.floor(p.posX), (int) Math.floor(p.posY + 0.2), (int) Math.floor(p.posZ))) {
                    occupants++;
                }
            }
            if (near) r.lastSeen = now;
            else if (now - r.lastSeen > EVICT_TICKS) { it.remove(); continue; }

            double dt = (now - r.lastStep) * secPerTick;
            r.lastStep = now;
            if (dt <= 0) continue;
            double outside = ClimateService.INSTANCE.sample(world, a).baseAir();
            RoomModel.Thermal t = r.geo.thermal();
            r.tempC = RoomModel.step(r.tempC, outside, t.sourceWatts() + occupants * bodyW, t.ua(), t.capacity(), dt);
        }
    }

    // ------------------------------------------------------------------ snapshot (server thread)

    /** Classify a cube of blocks around {@code centre} into a scanner snapshot. */
    static RoomScanner.Snapshot snapshot(World world, BlockPos centre, int radius) {
        // clamped both ways: a player above the build height (or below 0) still gets a 1-layer box
        int maxY = world.getHeight() - 1;
        int oy = Math.max(0, Math.min(maxY, centre.getY() - radius));
        int top = Math.max(oy, Math.min(maxY, centre.getY() + radius));
        int ox = centre.getX() - radius, oz = centre.getZ() - radius;
        int size = radius * 2 + 1;
        RoomScanner.Snapshot s = new RoomScanner.Snapshot(ox, oy, oz, size, top - oy + 1, size);
        ClimateTables tables = ClimateTables.get();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int x = 0; x < s.sx; x++) {
            for (int z = 0; z < s.sz; z++) {
                mp.setPos(ox + x, 64, oz + z);
                if (!world.isBlockLoaded(mp)) {
                    // Unknown terrain: mark open sky so any fill reaching it fails.
                    for (int y = 0; y < s.sy; y++) s.set(x, y, z, RoomScanner.Kind.PASSABLE, 0, 0, true);
                    continue;
                }
                int skyFrom = world.getPrecipitationHeight(mp).getY();
                for (int y = 0; y < s.sy; y++) {
                    int wy = oy + y;
                    mp.setY(wy);
                    IBlockState st = world.getBlockState(mp);
                    classify(world, mp, st, tables, s, x, y, z, wy >= skyFrom);
                }
            }
        }
        return s;
    }

    private static void classify(World world, BlockPos pos, IBlockState st, ClimateTables tables,
                                 RoomScanner.Snapshot s, int x, int y, int z, boolean sky) {
        Material m = st.getMaterial();
        if (m == Material.AIR) {
            s.set(x, y, z, RoomScanner.Kind.PASSABLE, 0, 0, sky);
            return;
        }
        Block b = st.getBlock();
        double heater = tables.heater(st);
        Boolean open = null;
        if (b instanceof BlockDoor) {
            open = st.getActualState(world, pos).getValue(BlockDoor.OPEN);
        } else if (b instanceof BlockTrapDoor) {
            open = st.getValue(BlockTrapDoor.OPEN);
        } else if (b instanceof BlockFenceGate) {
            open = st.getValue(BlockFenceGate.OPEN);
        } else if (b instanceof BlockFence || b instanceof BlockWall || b == Blocks.IRON_BARS) {
            open = Boolean.TRUE; // air passes between the posts
        }
        if (open != null) {
            if (open) s.set(x, y, z, RoomScanner.Kind.OPENING, 0, heater, sky);
            else s.set(x, y, z, RoomScanner.Kind.WALL, tables.wallConductance(st), heater, false);
            return;
        }
        if (m.isLiquid() || !m.blocksMovement()) {
            // Torches, plants, carpets, liquids: air volume (lava/fire still heat it).
            s.set(x, y, z, RoomScanner.Kind.PASSABLE, 0, heater, sky);
            return;
        }
        s.set(x, y, z, RoomScanner.Kind.WALL, tables.wallConductance(st), heater, false);
    }
}

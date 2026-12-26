package com.electrifiedded.archaiclib.haev.api.ree.wire;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Server-side hub for the free-wire store: the single place edits go through so that persistence,
 * the circuit network, and client rendering all stay in sync. It owns nothing itself — the actual
 * voxels live in each world's {@link WireSavedData} — but every add/remove routed here also marks the
 * save data dirty, flags the {@code ReeNetworkManager} for a rebuild, and fires a sync callback so a
 * packet layer can push the change to watching clients.
 *
 * <p>The sync + rebuild callbacks are injected (set once at mod init) to keep this class free of any
 * Forge networking / manager imports, so the wire package stays a self-contained, testable core.
 */
public final class ReeWireManager {

    public static final ReeWireManager INSTANCE = new ReeWireManager();

    /** Notified (world, changed block pos) after any edit, so a packet layer can resync that cell. */
    private BiConsumer<World, BlockPos> syncSink = (w, p) -> {};
    /** Notified (world) after any edit, so the circuit network can schedule a rebuild. */
    private java.util.function.Consumer<World> rebuildSink = w -> {};
    /**
     * Extra wire voxels that live OUTSIDE the store (device socket tiles), merged into targeting
     * and joint detection. Injected once at mod init so this package stays tile-free.
     */
    private java.util.function.BiFunction<World, BlockPos, java.util.Set<WireVoxel>> tileVoxelSource =
            (w, p) -> java.util.Set.of();

    /**
     * Cells owned by something that is not free wire — pixel parts. A reserved cell (a part's body)
     * accepts no wire at all; a pin cell is a regular conductor voxel that wires join, but only its
     * owner may add or remove it. Injected at mod init so this package stays content-free.
     */
    public interface CellReservation {
        CellReservation NONE = new CellReservation() {
            @Override public boolean isReserved(World world, int gx, int gy, int gz) { return false; }
            @Override public boolean isPin(World world, int gx, int gy, int gz) { return false; }
        };

        /** A non-conductive occupied cell (part body) at global pixel {@code (gx,gy,gz)}. */
        boolean isReserved(World world, int gx, int gy, int gz);

        /** An owned conductor cell (part pin) at global pixel {@code (gx,gy,gz)}. */
        boolean isPin(World world, int gx, int gy, int gz);
    }

    private CellReservation reservation = CellReservation.NONE;

    private ReeWireManager() {}

    public void setCellReservation(CellReservation r) {
        this.reservation = r == null ? CellReservation.NONE : r;
    }

    private static int gx(BlockPos pos, int x) { return pos.getX() * 16 + x; }
    private static int gy(BlockPos pos, int y) { return pos.getY() * 16 + y; }
    private static int gz(BlockPos pos, int z) { return pos.getZ() * 16 + z; }

    /** Whether global pixel {@code (gx,gy,gz)} belongs to a part body (no wire may go there). */
    public boolean isReserved(World world, int gx, int gy, int gz) {
        return reservation.isReserved(world, gx, gy, gz);
    }

    /** Whether global pixel {@code (gx,gy,gz)} is a part pin (a conductor wires may join). */
    public boolean isPin(World world, int gx, int gy, int gz) {
        return reservation.isPin(world, gx, gy, gz);
    }

    /**
     * The routing obstacle test every wire tool should use: any store voxel, or a part body. (Pins
     * are store conductors, so they are covered by the store check; tools splice ONTO them.)
     */
    public boolean isBlocked(World world, int gx, int gy, int gz) {
        return store(world).isOccupied(gx, gy, gz) || reservation.isReserved(world, gx, gy, gz);
    }

    public void setSyncSink(BiConsumer<World, BlockPos> sink) { this.syncSink = sink; }

    /** Notified (world) after any span edit, so a packet layer can resync the spans. */
    private java.util.function.Consumer<World> spanSyncSink = w -> {};

    public void setSpanSyncSink(java.util.function.Consumer<World> sink) {
        this.spanSyncSink = sink == null ? w -> {} : sink;
    }

    public SpanStore spans(World world) { return WireSavedData.forWorld(world).spans(); }

    /**
     * Add a free-angle span between two existing conductor cells (store voxels or device sockets).
     * Returns the span, or null if it duplicates one or an anchor is missing.
     */
    public WireSpan addSpan(World world, long keyA, long keyB, int material, boolean bare, double sagM) {
        if (world.isRemote || !hasConductor(world, keyA) || !hasConductor(world, keyB)) return null;
        return addSpan(world, keyA, WireSpan.centre(keyA), keyB, WireSpan.centre(keyB), material, bare, sagM);
    }

    /**
     * Add a span between two anchors at exact positions. A key is either a conductor cell (must
     * exist) or a free node ({@link SpanStore#newFreeKey()} or the key of an existing span end).
     */
    public WireSpan addSpan(World world, long keyA, double[] a, long keyB, double[] b, int material, boolean bare,
                            double sagM) {
        if (world.isRemote) return null;
        if (!WireSpan.isFree(keyA) && !hasConductor(world, keyA)) return null;
        if (!WireSpan.isFree(keyB) && !hasConductor(world, keyB)) return null;
        WireSavedData data = WireSavedData.forWorld(world);
        WireSpan s = data.spans().add(keyA, a, keyB, b, material, bare, sagM);
        if (s == null) return null;
        data.markDirty();
        rebuildSink.accept(world);
        spanSyncSink.accept(world);
        return s;
    }

    /** Cut a span at parameter t; returns the key of the node at the cut. */
    public long splitSpan(World world, int id, double t) {
        if (world.isRemote) return Long.MIN_VALUE;
        WireSavedData data = WireSavedData.forWorld(world);
        long key = data.spans().split(id, t);
        data.markDirty();
        rebuildSink.accept(world);
        spanSyncSink.accept(world);
        return key;
    }

    /** Change a span's properties (insulation burnt off, …) keeping its id and ends. */
    public void replaceSpan(World world, WireSpan s) {
        if (world.isRemote) return;
        WireSavedData data = WireSavedData.forWorld(world);
        data.spans().replace(s);
        data.markDirty();
        rebuildSink.accept(world);
        spanSyncSink.accept(world);
    }

    public boolean removeSpan(World world, int id) {
        if (world.isRemote) return false;
        WireSavedData data = WireSavedData.forWorld(world);
        if (data.spans().remove(id) == null) return false;
        data.markDirty();
        rebuildSink.accept(world);
        spanSyncSink.accept(world);
        return true;
    }

    /** Whether a conductor (store voxel or socket) occupies the cell. */
    public boolean hasConductor(World world, long cellKey) {
        BlockPos bp = BlockPos.fromLong(cellKey >> 12);
        int c = (int) (cellKey & 0xFFF);
        int x = c & 0xF, y = (c >> 4) & 0xF, z = (c >> 8) & 0xF;
        for (WireVoxel v : voxelsAt(world, bp)) {
            if (!v.isIron() && v.x() == x && v.y() == y && v.z() == z) return true;
        }
        return false;
    }
    public void setRebuildSink(java.util.function.Consumer<World> sink) { this.rebuildSink = sink; }
    public void setTileVoxelSource(
            java.util.function.BiFunction<World, BlockPos, java.util.Set<WireVoxel>> source) {
        this.tileVoxelSource = source == null ? (w, p) -> java.util.Set.of() : source;
    }

    /**
     * ALL wire voxels at a block position: player-laid store pixels PLUS device-tile sockets.
     * This is what makes sockets tangible to targeting tools and visible to joint auto-detection.
     */
    public java.util.Set<WireVoxel> voxelsAt(World world, BlockPos pos) {
        java.util.Set<WireVoxel> all = new java.util.LinkedHashSet<>(store(world).at(pos.toLong()));
        all.addAll(tileVoxelSource.apply(world, pos));
        return all;
    }

    public WireStore store(World world) {
        return WireSavedData.forWorld(world).store();
    }

    /**
     * Add a wire voxel at a block position. Returns false if it was already there, or if the cell
     * belongs to a part (body or pin) — parts own their cells.
     */
    public boolean add(World world, BlockPos pos, WireVoxel v) {
        if (world.isRemote) return false;
        int x = gx(pos, v.x()), y = gy(pos, v.y()), z = gz(pos, v.z());
        if (reservation.isReserved(world, x, y, z) || reservation.isPin(world, x, y, z)) return false;
        return addOwned(world, pos, v);
    }

    /** Add bypassing part reservations — for the part system placing its own pins. */
    public boolean addOwned(World world, BlockPos pos, WireVoxel v) {
        if (world.isRemote) return false;
        WireSavedData data = WireSavedData.forWorld(world);
        if (!data.store().add(pos.toLong(), v)) return false;
        data.markDirty();
        afterEdit(world, pos);
        return true;
    }

    /** Remove a wire voxel. Returns false if it wasn't present or is a part's pin. */
    public boolean remove(World world, BlockPos pos, WireVoxel v) {
        if (world.isRemote) return false;
        if (!v.isIron() && reservation.isPin(world, gx(pos, v.x()), gy(pos, v.y()), gz(pos, v.z()))) {
            return false;
        }
        return removeOwned(world, pos, v);
    }

    /** Remove bypassing part reservations — for the part system removing its own pins. */
    public boolean removeOwned(World world, BlockPos pos, WireVoxel v) {
        if (world.isRemote) return false;
        WireSavedData data = WireSavedData.forWorld(world);
        if (!data.store().remove(pos.toLong(), v)) return false;
        // Strand bookkeeping: cutting any cell of a laid strand splits/trims it (a burnout literally
        // cuts the wire into two independent strands).
        long removedKey = com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler.cellKey(pos.toLong(), v.x(), v.y(), v.z());
        data.strands().onCellRemoved(removedKey);
        // A span loses its anchor with the cell: it falls (is removed) too.
        if (!v.isIron()) {
            boolean any = false;
            for (WireSpan sp : data.spans().at(removedKey)) { data.spans().remove(sp.id()); any = true; }
            if (any) spanSyncSink.accept(world);
        }
        data.markDirty();
        afterEdit(world, pos);
        return true;
    }

    /**
     * Explicitly join two face-adjacent free-wire cells. Both contact masks change together, so a
     * thin strand can never be electrically half-connected. Device sockets already expose all faces;
     * joining a store strand to a socket only needs the store-side mask and is handled by
     * {@link #expose(World, BlockPos, WireVoxel, net.minecraft.util.EnumFacing)}.
     */
    public boolean connect(World world, BlockPos aPos, WireVoxel a,
                           BlockPos bPos, WireVoxel b, net.minecraft.util.EnumFacing fromA) {
        if (world.isRemote || !a.fusesWith(b) || a.isIron() || b.isIron()) return false;
        WireSavedData data = WireSavedData.forWorld(world);
        WireStore store = data.store();
        // Kind-aware lookups: a cell may also hold an iron core pixel; splicing means the CONDUCTOR.
        WireVoxel liveA = store.voxelAt(aPos.toLong(), a.x(), a.y(), a.z(), a.kind());
        WireVoxel liveB = store.voxelAt(bPos.toLong(), b.x(), b.y(), b.z(), b.kind());
        if (liveA == null || liveB == null) return false;
        boolean changedA = store.replace(aPos.toLong(), liveA, liveA.withContact(fromA));
        boolean changedB = store.replace(bPos.toLong(), liveB, liveB.withContact(fromA.getOpposite()));
        if (!changedA || !changedB) return false;
        data.markDirty();
        afterEdit(world, aPos);
        if (!aPos.equals(bPos)) afterEdit(world, bPos);
        return true;
    }

    /** Expose one free-wire face to an all-face device socket or a legacy conductor. */
    public boolean expose(World world, BlockPos pos, WireVoxel voxel, net.minecraft.util.EnumFacing face) {
        if (world.isRemote || voxel.isIron()) return false;
        WireSavedData data = WireSavedData.forWorld(world);
        WireVoxel live = data.store().voxelAt(pos.toLong(), voxel.x(), voxel.y(), voxel.z(), voxel.kind());
        if (live == null || live.connects(face)) return false;
        if (!data.store().replace(pos.toLong(), live, live.withContact(face))) return false;
        data.markDirty();
        afterEdit(world, pos);
        return true;
    }

    /** Voxels currently at a block position (server side). */
    public Set<WireVoxel> at(World world, BlockPos pos) {
        return store(world).at(pos.toLong());
    }

    private void afterEdit(World world, BlockPos pos) {
        rebuildSink.accept(world);
        syncSink.accept(world, pos);
    }

    /** The chunk a block position lives in — used by the sync layer to target watching players. */
    public static ChunkPos chunkOf(BlockPos pos) {
        return new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
    }
}

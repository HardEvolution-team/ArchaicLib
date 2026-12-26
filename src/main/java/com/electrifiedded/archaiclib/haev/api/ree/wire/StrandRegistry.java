package com.electrifiedded.archaiclib.haev.api.ree.wire;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * The identity layer that turns laid voxels into <b>strands</b> — one spool-laid wire is one logical
 * segment with an ordered cell list and a real length, not just a pile of pixels. Pure and
 * World-free; owned by {@link WireSavedData} so strands persist with the world.
 *
 * <p>Why this exists: the voxel grid is the <em>connectivity</em> model, but tools and feedback need
 * the <em>object</em> — how long the strand is, whether burning one link splits it in two, which
 * voxels belong together. {@code #onCellRemoved} maintains that object through edits: removing a
 * middle cell splits the strand into two independent ones (a burnout literally cuts the wire),
 * removing an end trims it, removing the last cell retires it.
 */
public final class StrandRegistry {

    /** One laid strand: ordered global-cell keys along the A* path plus its real length. */
    public static final class Strand {
        private final long id;
        private final long[] cells;

        Strand(long id, long[] cells) { this.id = id; this.cells = cells; }

        public long id() { return id; }

        /** Ordered global-cell keys ({@code CircuitAssembler#cellKey}) along the path. */
        public long[] cells() { return cells.clone(); }

        /** Real occupied length: every step is one face move of one pixel. */
        public double lengthM() { return Math.max(0, cells.length - 1) * WireMaterial.VOXEL_SIZE_M; }
    }

    private final Long2ObjectOpenHashMap<Strand> byId = new Long2ObjectOpenHashMap<>();
    private final Long2LongOpenHashMap cellToStrand = new Long2LongOpenHashMap();
    private long nextId = 1;

    /** Register a newly laid strand from an ordered path of global pixel coordinates. */
    public Strand register(List<int[]> globalPath) {
        long[] cells = new long[globalPath.size()];
        for (int i = 0; i < globalPath.size(); i++) cells[i] = cellKeyOf(globalPath.get(i));
        Strand s = new Strand(nextId++, cells);
        byId.put(s.id(), s);
        for (long c : cells) cellToStrand.put(c, s.id());
        return s;
    }

    public Strand byCell(long cellKey) {
        long sid = cellToStrand.get(cellKey);
        return sid == 0 ? null : byId.get(sid);
    }

    /**
     * Update the registry after a voxel was removed from the world: a middle removal splits the
     * strand in two, an end removal trims it (keeping the strand's identity), the last cell retires
     * it. No-op for cells that never belonged to a strand (hand-painted pixel wire, sockets).
     */
    public void onCellRemoved(long cellKey) {
        long sid = cellToStrand.get(cellKey);
        if (sid == 0) return;
        Strand s = byId.get(sid);
        detach(s);

        int cut = -1;
        for (int i = 0; i < s.cells.length; i++) {
            if (s.cells[i] == cellKey) { cut = i; break; }
        }
        if (cut < 0) return; // stale mapping; already detached above, nothing else to do

        List<Long> head = new ArrayList<>(), tail = new ArrayList<>();
        for (int i = 0; i < cut; i++) head.add(s.cells[i]);
        for (int i = cut + 1; i < s.cells.length; i++) tail.add(s.cells[i]);

        // Identity rule: the surviving piece touching the strand's FIRST cell keeps the original id;
        // a genuine middle split re-ids its tail so the two halves are distinct objects.
        attach(new Strand(s.id(), toKeys(head)));
        attach(new Strand(nextId++, toKeys(tail)));
    }

    private static long[] toKeys(List<Long> cells) {
        long[] out = new long[cells.size()];
        for (int i = 0; i < out.length; i++) out[i] = cells.get(i);
        return out;
    }

    private void attach(Strand s) {
        if (s.cells().length == 0) return; // empty pieces are retired, not stored
        byId.put(s.id(), s);
        for (long c : s.cells) cellToStrand.put(c, s.id());
    }

    private void detach(Strand s) {
        byId.remove(s.id());
        for (long c : s.cells) cellToStrand.remove(c);
    }

    public boolean isEmpty() { return byId.isEmpty(); }

    // ------------------------------------------------------------------
    // Geometry helpers (global pixel <-> cellKey)
    // ------------------------------------------------------------------

    private static long cellKeyOf(int[] g) {
        BlockPos bp = new BlockPos(Math.floorDiv(g[0], 16), Math.floorDiv(g[1], 16), Math.floorDiv(g[2], 16));
        return CircuitAssembler.cellKey(bp.toLong(),
                Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16));
    }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (Strand s : byId.values()) {
            NBTTagCompound e = new NBTTagCompound();
            e.setLong("id", s.id());
            long[] cells = s.cells();
            e.setIntArray("c", toInts(cells));
            list.appendTag(e);
        }
        tag.setTag("Strands", list);
        tag.setLong("NextId", nextId);
        return tag;
    }

    /** Cell keys pack into 48 bits, so they fit two ints each without loss. */
    private static int[] toInts(long[] keys) {
        int[] out = new int[keys.length * 2];
        for (int i = 0; i < keys.length; i++) {
            out[i * 2] = (int) (keys[i] >> 32);
            out[i * 2 + 1] = (int) keys[i];
        }
        return out;
    }

    private static long[] toLongs(int[] ints) {
        long[] out = new long[ints.length / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = ((long) ints[i * 2] << 32) | (ints[i * 2 + 1] & 0xFFFFFFFFL);
        }
        return out;
    }

    public void readFromNBT(NBTTagCompound tag) {
        byId.clear();
        cellToStrand.clear();
        NBTTagList list = tag.getTagList("Strands", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound e = list.getCompoundTagAt(i);
            long[] cells = toLongs(e.getIntArray("c"));
            Strand s = new Strand(e.getLong("id"), cells);
            byId.put(s.id(), s);
            for (long c : cells) cellToStrand.put(c, s.id());
            nextId = Math.max(nextId, s.id() + 1);
        }
        nextId = Math.max(nextId, tag.getLong("NextId"));
    }
}

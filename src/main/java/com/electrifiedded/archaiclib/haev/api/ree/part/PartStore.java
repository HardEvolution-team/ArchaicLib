package com.electrifiedded.archaiclib.haev.api.ree.part;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The parts of one dimension: id → instance, plus a cell index (global cell key → owning part) that
 * answers "is this pixel a part pin / part body?" in O(1) for wire tools, routing and picking. Pure
 * and World-free (NBT round-trip), like {@code WireStore}.
 */
public final class PartStore {

    private final Int2ObjectLinkedOpenHashMap<PartInstance> byId = new Int2ObjectLinkedOpenHashMap<>();
    private final Long2IntOpenHashMap owner = new Long2IntOpenHashMap();
    private final LongOpenHashSet pins = new LongOpenHashSet();
    private int nextId = 1;
    /** Parts whose definition is unknown right now (e.g. a schematic file with a typo): kept verbatim. */
    private final NBTTagList orphans = new NBTTagList();

    public int nextId() { return nextId++; }

    public PartInstance get(int id) { return byId.get(id); }

    public Collection<PartInstance> all() { return byId.values(); }

    public boolean isEmpty() { return byId.isEmpty(); }

    /** Owning part id of a global cell key, or 0. */
    public int ownerAt(long cellKey) { return owner.get(cellKey); }

    public boolean isPin(long cellKey) { return pins.contains(cellKey); }

    public boolean isBody(long cellKey) { return owner.containsKey(cellKey) && !pins.contains(cellKey); }

    /** Whether every cell of the prospective part is free of other parts. */
    public boolean cellsFree(PartInstance candidate) {
        for (int[] c : candidate.def().allCells()) {
            if (owner.containsKey(PartInstance.cellKey(candidate.globalCell(c)))) return false;
        }
        return true;
    }

    public void put(PartInstance p) {
        byId.put(p.id(), p);
        for (int[] g : p.pinCells()) {
            long k = PartInstance.cellKey(g);
            owner.put(k, p.id());
            pins.add(k);
        }
        for (int[] g : p.bodyCellsGlobal()) owner.put(PartInstance.cellKey(g), p.id());
        nextId = Math.max(nextId, p.id() + 1);
    }

    public PartInstance remove(int id) {
        PartInstance p = byId.remove(id);
        if (p == null) return null;
        for (int[] g : p.pinCells()) {
            long k = PartInstance.cellKey(g);
            owner.remove(k);
            pins.remove(k);
        }
        for (int[] g : p.bodyCellsGlobal()) owner.remove(PartInstance.cellKey(g));
        return p;
    }

    public void clear() {
        byId.clear();
        owner.clear();
        pins.clear();
    }

    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (PartInstance p : byId.values()) list.appendTag(p.writeToNBT());
        for (int i = 0; i < orphans.tagCount(); i++) list.appendTag(orphans.getCompoundTagAt(i).copy());
        tag.setTag("Parts", list);
        tag.setInteger("NextId", nextId);
        return tag;
    }

    /** Load; returns parts that could not be restored (unknown definition) count. */
    public int readFromNBT(NBTTagCompound tag) {
        clear();
        while (orphans.tagCount() > 0) orphans.removeTag(0);
        int dropped = 0;
        NBTTagList list = tag.getTagList("Parts", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound t = list.getCompoundTagAt(i);
            PartInstance p = PartInstance.readFromNBT(t);
            if (p == null) {
                dropped++;
                orphans.appendTag(t.copy()); // definition missing: keep it until it comes back
                nextId = Math.max(nextId, t.getInteger("id") + 1);
                continue;
            }
            put(p);
        }
        nextId = Math.max(nextId, tag.getInteger("NextId"));
        return dropped;
    }

    public List<PartInstance> snapshot() { return new ArrayList<>(byId.values()); }

    public int orphanCount() { return orphans.tagCount(); }

    public void addOrphan(NBTTagCompound t) { orphans.appendTag(t); }
}

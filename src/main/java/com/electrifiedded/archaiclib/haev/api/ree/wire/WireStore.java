package com.electrifiedded.archaiclib.haev.api.ree.wire;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The free-wire store for one dimension: which {@link WireVoxel}s live at which block position, held
 * outside the block system entirely. This is what lets pixel wire coexist with anything — it is not a
 * block, so a cell can hold water, a slab, or air <em>and</em> wire at once; placing wire never
 * replaces the block that's there, and any number of pixels can share a position.
 *
 * <p>Pure and World-free (keyed by {@link BlockPos#toLong()}, fastutil-backed, NBT round-trip), so it
 * is unit-testable and can be driven by a {@code WorldSavedData} for persistence and by the network
 * manager for connectivity. Machine sockets are <em>not</em> stored here — those live on the device
 * tiles; this store is only the player-laid conductor pixels.
 */
public final class WireStore {

    /** Insertion-ordered per block so serialization + rendering are deterministic. */
    private final Long2ObjectOpenHashMap<LinkedHashSet<WireVoxel>> byBlock = new Long2ObjectOpenHashMap<>();

    /** Add a voxel at a block position. Returns false if that exact cell already holds it. */
    public boolean add(long blockPos, WireVoxel v) {
        return byBlock.computeIfAbsent(blockPos, k -> new LinkedHashSet<>()).add(v);
    }

    /** Remove a voxel. Returns false if it wasn't present. Drops the block entry when it empties. */
    public boolean remove(long blockPos, WireVoxel v) {
        LinkedHashSet<WireVoxel> set = byBlock.get(blockPos);
        if (set == null || !set.remove(v)) return false;
        if (set.isEmpty()) byBlock.remove(blockPos);
        return true;
    }

    /** Replace the contact mask of an existing voxel without changing its logical cell identity. */
    public boolean replace(long blockPos, WireVoxel before, WireVoxel after) {
        LinkedHashSet<WireVoxel> set = byBlock.get(blockPos);
        if (set == null || !set.remove(before)) return false;
        set.add(after);
        return true;
    }

    /** Find the physical voxel occupying a local cell, regardless of its contact mask. */
    public WireVoxel voxelAt(long blockPos, int x, int y, int z) {
        LinkedHashSet<WireVoxel> set = byBlock.get(blockPos);
        if (set == null) return null;
        for (WireVoxel v : set) if (v.x() == x && v.y() == y && v.z() == z) return v;
        return null;
    }

    /**
     * Find the voxel of a specific {@link Kind} in a local cell. A cell may physically hold both a
     * copper strand and an iron core pixel (identity includes kind), so callers that mean
     * "the conductor here" must ask by kind instead of taking whichever came first.
     */
    public WireVoxel voxelAt(long blockPos, int x, int y, int z, WireVoxel.Kind kind) {
        LinkedHashSet<WireVoxel> set = byBlock.get(blockPos);
        if (set == null) return null;
        for (WireVoxel v : set) {
            if (v.x() == x && v.y() == y && v.z() == z && v.kind() == kind) return v;
        }
        return null;
    }

    /** The voxels at a block position (empty if none). Unmodifiable. */
    public Set<WireVoxel> at(long blockPos) {
        LinkedHashSet<WireVoxel> set = byBlock.get(blockPos);
        return set == null ? Set.of() : Collections.unmodifiableSet(set);
    }

    public boolean hasAny(long blockPos) {
        LinkedHashSet<WireVoxel> set = byBlock.get(blockPos);
        return set != null && !set.isEmpty();
    }

    /** Every block position that currently holds at least one wire voxel. */
    public LongSet positions() {
        return new LongOpenHashSet(byBlock.keySet());
    }

    public boolean isEmpty() { return byBlock.isEmpty(); }

    /** Whether a global voxel cell {@code (gx,gy,gz)} (blockPos*16 + local) holds any wire. */
    public boolean isOccupied(int gx, int gy, int gz) {
        return voxelAtGlobal(gx, gy, gz, null) != null;
    }

    /**
     * Whether a global voxel cell holds a <b>conductor</b> (any kind except IRON). This is the
     * correct occupancy test for laying copper: an iron core pixel does not block winding a strand
     * into the same cell family — and tools that mean "is there wire here" should not be confused
     * by core pixels.
     */
    public boolean hasConductor(int gx, int gy, int gz) {
        WireVoxel v = voxelAtGlobal(gx, gy, gz, null);
        return v != null && !v.isIron();
    }

    /** Whether a global voxel cell holds an iron (magnetic core) pixel. */
    public boolean hasIron(int gx, int gy, int gz) {
        return voxelAtGlobal(gx, gy, gz, WireVoxel.Kind.IRON) != null;
    }

    private WireVoxel voxelAtGlobal(int gx, int gy, int gz, WireVoxel.Kind kind) {
        long bp = new BlockPos(Math.floorDiv(gx, 16), Math.floorDiv(gy, 16), Math.floorDiv(gz, 16)).toLong();
        LinkedHashSet<WireVoxel> set = byBlock.get(bp);
        if (set == null) return null;
        int cx = Math.floorMod(gx, 16), cy = Math.floorMod(gy, 16), cz = Math.floorMod(gz, 16);
        for (WireVoxel v : set) {
            if (v.x() != cx || v.y() != cy || v.z() != cz) continue;
            if (kind == null || v.kind() == kind) return v;
        }
        return null;
    }

    public void clear() { byBlock.clear(); }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        NBTTagList list = new NBTTagList();
        for (Long2ObjectMap.Entry<LinkedHashSet<WireVoxel>> e : byBlock.long2ObjectEntrySet()) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setLong("p", e.getLongKey());
            LinkedHashSet<WireVoxel> set = e.getValue();
            int[] packed = new int[set.size()];
            byte[] contacts = new byte[set.size()];
            int i = 0;
            for (WireVoxel v : set) {
                packed[i] = v.packed() & 0xFFFF;
                contacts[i] = (byte) v.storedContacts();
                i++;
            }
            entry.setIntArray("v", packed);
            entry.setByteArray("c", contacts); // absent in legacy worlds: read as all exposed faces
            list.appendTag(entry);
        }
        tag.setTag("Wires", list);
        return tag;
    }

    public void readFromNBT(NBTTagCompound tag) {
        byBlock.clear();
        NBTTagList list = tag.getTagList("Wires", 10); // 10 = compound
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            long pos = entry.getLong("p");
            int[] packed = entry.getIntArray("v");
            byte[] contacts = entry.getByteArray("c");
            LinkedHashSet<WireVoxel> set = new LinkedHashSet<>();
            for (int j = 0; j < packed.length; j++) {
                // No contact array means an old save: its former implicit adjacency remains intact.
                int mask = j < contacts.length ? contacts[j] & 0xFF : WireVoxel.ALL_CONTACTS;
                set.add(WireVoxel.fromPacked((short) packed[j], mask));
            }
            if (!set.isEmpty()) byBlock.put(pos, set);
        }
    }
}

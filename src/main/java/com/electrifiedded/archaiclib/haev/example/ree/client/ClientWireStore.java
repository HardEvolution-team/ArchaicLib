package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;

import java.util.Set;

/**
 * The client's mirror of the server free-wire store for the current world: what the
 * {@link WireWorldRenderer} draws and what the wire items ray-trace against on the client. Fed by the
 * REE sync packets (a full per-cell push on chunk watch, and per-cell deltas on edit). A single
 * static instance is enough — the client is only ever in one world at a time, and it's cleared on
 * world unload.
 */
public final class ClientWireStore {

    public static final WireStore STORE = new WireStore();

    /** Edit counter per block (renderers rebuild a block's cached geometry when it moves). */
    private static final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap VERSION =
            new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
    private static int epoch;

    /** Version of a block's wire: changes on every edit of it and on every full clear. */
    public static int version(long key) { return VERSION.get(key) * 31 + epoch; }

    private ClientWireStore() {}

    /** Replace the voxels at one cell with the server's full set for that cell. */
    public static void set(BlockPos pos, Set<WireVoxel> voxels) {
        long key = pos.toLong();
        VERSION.addTo(key, 1);
        for (WireVoxel v : new java.util.ArrayList<>(STORE.at(key))) STORE.remove(key, v);
        for (WireVoxel v : voxels) STORE.add(key, v);
    }

    public static void clear() {
        STORE.clear();
        VERSION.clear();
        epoch++;
    }
}

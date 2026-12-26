package com.electrifiedded.archaiclib.haev.api.ree.wire;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

/**
 * Persistence for one dimension's {@link WireStore}: a {@link WorldSavedData} so free-wire voxels
 * survive save/load exactly like block data would, even though the wire is <em>not</em> a block.
 * Stored in the per-world storage under a fixed key; {@link #forWorld} lazily creates/loads it.
 */
public final class WireSavedData extends WorldSavedData {

    private static final String KEY = "haevutilapi_ree_wires";

    private final WireStore store = new WireStore();
    /** Logical strands (spool-laid wire identity) — see {@link StrandRegistry}. */
    private final StrandRegistry strands = new StrandRegistry();
    /** Free-angle spans (any direction, forks) between conductor cells. */
    private final SpanStore spans = new SpanStore();

    public WireSavedData() { super(KEY); }

    public WireSavedData(String name) { super(name); }

    public WireStore store() { return store; }

    public StrandRegistry strands() { return strands; }

    public SpanStore spans() { return spans; }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        store.readFromNBT(nbt);
        // Older worlds have no strand tag: an empty registry is the correct migration — voxels keep
        // conducting through their stored contact masks regardless.
        if (nbt.hasKey("Strands")) strands.readFromNBT(nbt);
        if (nbt.hasKey("Spans")) spans.readFromNBT(nbt);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        store.writeToNBT(nbt);
        strands.writeToNBT(nbt);
        spans.writeToNBT(nbt);
        return nbt;
    }

    /** The wire data for {@code world}, loading or creating it in the world's map storage. */
    public static WireSavedData forWorld(World world) {
        MapStorage storage = world.getPerWorldStorage();
        WireSavedData data = (WireSavedData) storage.getOrLoadData(WireSavedData.class, KEY);
        if (data == null) {
            data = new WireSavedData();
            storage.setData(KEY, data);
        }
        return data;
    }
}

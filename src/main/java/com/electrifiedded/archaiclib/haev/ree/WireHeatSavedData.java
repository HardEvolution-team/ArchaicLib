package com.electrifiedded.archaiclib.haev.ree;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Persistence for the accumulated temperature of every current-carrying wire segment in one
 * dimension, keyed by the segment's {@code CircuitAssembler#cellKey global-cell key}. Mirrors
 * {@link CoreHeatSavedData}: a {@link WorldSavedData} so a glowing (or nearly-molten) strand
 * survives save/load. °C stored as doubles — segments are tiny, so sub-degree precision matters for
 * the staged-effect thresholds.
 */
public final class WireHeatSavedData extends WorldSavedData {

    private static final String KEY = "haevutilapi_ree_wire_heat";

    private final Map<Long, Double> tempByCell = new HashMap<>();

    public WireHeatSavedData() { super(KEY); }

    public WireHeatSavedData(String name) { super(name); }

    public double get(long cellKey, double dflt) {
        return tempByCell.getOrDefault(cellKey, dflt);
    }

    public void set(long cellKey, double celsius) {
        tempByCell.put(cellKey, celsius);
        markDirty();
    }

    public void remove(long cellKey) {
        if (tempByCell.remove(cellKey) != null) markDirty();
    }

    /** Forget cooled-down entries so the map can't grow without bound on huge networks. */
    public void pruneCooled(double ambientC) {
        Iterator<Map.Entry<Long, Double>> it = tempByCell.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() <= ambientC + 0.5) it.remove();
        }
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        tempByCell.clear();
        NBTTagList list = nbt.getTagList("Segments", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound e = list.getCompoundTagAt(i);
            tempByCell.put(e.getLong("k"), e.getDouble("t"));
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        NBTTagList list = new NBTTagList();
        for (Map.Entry<Long, Double> e : tempByCell.entrySet()) {
            NBTTagCompound c = new NBTTagCompound();
            c.setLong("k", e.getKey());
            c.setDouble("t", e.getValue());
            list.appendTag(c);
        }
        nbt.setTag("Segments", list);
        return nbt;
    }

    public static WireHeatSavedData forWorld(World world) {
        MapStorage storage = world.getPerWorldStorage();
        WireHeatSavedData data = (WireHeatSavedData) storage.getOrLoadData(WireHeatSavedData.class, KEY);
        if (data == null) {
            data = new WireHeatSavedData();
            storage.setData(KEY, data);
        }
        return data;
    }
}

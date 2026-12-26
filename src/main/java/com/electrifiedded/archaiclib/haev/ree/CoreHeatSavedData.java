package com.electrifiedded.archaiclib.haev.ree;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * Persistence for the accumulated temperature of every magnetic core in one dimension, keyed by the
 * core's {@link com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticCore#canonicalKey canonical cell key}.
 * A {@link WorldSavedData} so a heated (or nearly-molten) core survives save/load, mirroring
 * {@code WireSavedData}. °C stored as whole degrees (a short-ish int) — precision below 1° is noise.
 */
public final class CoreHeatSavedData extends WorldSavedData {

    private static final String KEY = "haevutilapi_ree_core_heat";

    private final Map<Long, Double> tempByCore = new HashMap<>();

    public CoreHeatSavedData() { super(KEY); }

    public CoreHeatSavedData(String name) { super(name); }

    public double get(long coreKey, double dflt) {
        return tempByCore.getOrDefault(coreKey, dflt);
    }

    public void set(long coreKey, double celsius) {
        tempByCore.put(coreKey, celsius);
        markDirty();
    }

    public void remove(long coreKey) {
        if (tempByCore.remove(coreKey) != null) markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        tempByCore.clear();
        NBTTagList list = nbt.getTagList("Cores", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound e = list.getCompoundTagAt(i);
            tempByCore.put(e.getLong("k"), e.getDouble("t"));
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        NBTTagList list = new NBTTagList();
        for (Map.Entry<Long, Double> e : tempByCore.entrySet()) {
            NBTTagCompound c = new NBTTagCompound();
            c.setLong("k", e.getKey());
            c.setDouble("t", e.getValue());
            list.appendTag(c);
        }
        nbt.setTag("Cores", list);
        return nbt;
    }

    public static CoreHeatSavedData forWorld(World world) {
        MapStorage storage = world.getPerWorldStorage();
        CoreHeatSavedData data = (CoreHeatSavedData) storage.getOrLoadData(CoreHeatSavedData.class, KEY);
        if (data == null) {
            data = new CoreHeatSavedData();
            storage.setData(KEY, data);
        }
        return data;
    }
}

package com.electrifiedded.archaiclib.haev.api.ree.part;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

/** Per-dimension persistence of the {@link PartStore}. */
public final class PartSavedData extends WorldSavedData {

    public static final String KEY = "haevutilapi_ree_parts";

    private final PartStore store = new PartStore();

    public PartSavedData() { super(KEY); }

    public PartSavedData(String name) { super(name); }

    public PartStore store() { return store; }

    public static PartSavedData forWorld(World world) {
        MapStorage storage = world.getPerWorldStorage();
        PartSavedData data = (PartSavedData) storage.getOrLoadData(PartSavedData.class, KEY);
        if (data == null) {
            data = new PartSavedData();
            storage.setData(KEY, data);
        }
        return data;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        store.readFromNBT(nbt);
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        return store.writeToNBT(nbt);
    }
}

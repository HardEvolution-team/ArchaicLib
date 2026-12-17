package com.electrifiedded.archaiclib.modern.data;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

/**
 * MCreator "map/global variables" as one NBT-backed WorldSavedData (global map storage, saved with the world).
 * No per-tick network spam like MCreator's syncData(): sync only what the client needs yourself.
 * <pre> ModernVars v = ModernVars.get(world, "man_mapvars"); v.add("timer_global", 1); </pre>
 */
public class ModernVars extends WorldSavedData {
    private NBTTagCompound data = new NBTTagCompound();

    public ModernVars(String name) { super(name); }

    public static ModernVars get(World world, String name) {
        MapStorage s = world.getMapStorage();
        if (s == null) return new ModernVars(name);
        ModernVars v = (ModernVars) s.getOrLoadData(ModernVars.class, name);
        if (v == null) { v = new ModernVars(name); s.setData(name, v); }
        return v;
    }

    public double getDouble(String k, double def) { return data.hasKey(k) ? data.getDouble(k) : def; }
    public double getDouble(String k) { return data.getDouble(k); }
    public void setDouble(String k, double v) { data.setDouble(k, v); markDirty(); }
    public double add(String k, double d) { double v = data.getDouble(k) + d; setDouble(k, v); return v; }
    public boolean getBool(String k) { return data.getBoolean(k); }
    public void setBool(String k, boolean v) { data.setBoolean(k, v); markDirty(); }
    public String getString(String k) { return data.getString(k); }
    public void setString(String k, String v) { data.setString(k, v); markDirty(); }
    public NBTTagCompound raw() { return data; }

    @Override public void readFromNBT(NBTTagCompound nbt) { data = nbt.getCompoundTag("vars"); }
    @Override public NBTTagCompound writeToNBT(NBTTagCompound nbt) { nbt.setTag("vars", data); return nbt; }
}

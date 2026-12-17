package com.electrifiedded.archaiclib.modern.horror;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

/**
 * Per-player counters a monster remembers across deaths and relogs (persisted player NBT, one compound per
 * namespace): encounters, escapes, times it was spotted... used to make it bolder the more the player meets it.
 */
public final class VictimMemory {
    private VictimMemory() {}

    public static NBTTagCompound of(EntityPlayer p, String ns) {
        NBTTagCompound data = p.getEntityData();
        if (!data.hasKey(EntityPlayer.PERSISTED_NBT_TAG)) data.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
        NBTTagCompound persisted = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        String key = ns + "_memory";
        if (!persisted.hasKey(key)) persisted.setTag(key, new NBTTagCompound());
        return persisted.getCompoundTag(key);
    }

    public static int get(EntityPlayer p, String ns, String key) { return of(p, ns).getInteger(key); }

    public static int add(EntityPlayer p, String ns, String key, int n) {
        NBTTagCompound m = of(p, ns);
        int v = m.getInteger(key) + n;
        m.setInteger(key, v);
        return v;
    }

    /** 1 + step * count, capped: a multiplier that grows with how often something happened */
    public static double boldness(EntityPlayer p, String ns, String key, double step, double cap) {
        return Math.min(cap, 1 + step * get(p, ns, key));
    }
}

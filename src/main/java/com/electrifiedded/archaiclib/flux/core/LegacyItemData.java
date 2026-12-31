package com.electrifiedded.archaiclib.flux.core;

import net.minecraft.item.Item;
import net.minecraft.nbt.NBTTagCompound;

import java.math.BigInteger;

import com.electrifiedded.archaiclib.flux.api.FluxMath;

/**
 * Earlier builds kept item charge under a private "UnifiedFlux" tag, where the item's own mod and
 * everything built on it could not see it. Stacks saved that way get their mod's own tag back on load.
 */
public final class LegacyItemData {
    private static final String KEY = "UnifiedFlux";
    private static final String MEK = "mekData";

    private LegacyItemData() {}

    public static void migrate(NBTTagCompound tag, Item item) {
        if (tag.hasKey(MEK, 10)) {
            NBTTagCompound mek = tag.getCompoundTag(MEK);
            if (mek.hasKey(KEY, 10)) mek.setDouble("energyStored", take(mek));
        }
        if (!tag.hasKey(KEY, 10)) return;
        String mod = item == null || item.getRegistryName() == null ? "" : item.getRegistryName().getNamespace();
        migrate(tag, mod);
    }

    static void migrate(NBTTagCompound tag, String mod) {
        double charge = take(tag);
        if (mod.startsWith("galacticraft")) tag.setFloat("electricity", (float) charge);
        else if (mod.equals("gregtech")) tag.setLong("Charge", (long) charge);
        else if (mod.equals("hbm")) tag.setLong("charge", (long) charge);
        else tag.setDouble("charge", charge); // IC2 and every addon that uses its item manager
    }

    private static double take(NBTTagCompound tag) {
        NBTTagCompound old = tag.getCompoundTag(KEY);
        tag.removeTag(KEY);
        return FluxMath.hyeu(old.hasKey("FluxBig", 7) ? new BigInteger(old.getByteArray("FluxBig")) : BigInteger.valueOf(old.getLong("Flux")));
    }
}

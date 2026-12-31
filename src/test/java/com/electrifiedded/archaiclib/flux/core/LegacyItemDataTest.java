package com.electrifiedded.archaiclib.flux.core;

import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;

class LegacyItemDataTest {
    private static NBTTagCompound old(double hyeu) {
        NBTTagCompound flux = new NBTTagCompound();
        flux.setLong("Flux", (long) (hyeu * 1_000_000));
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("UnifiedFlux", flux);
        return tag;
    }

    @Test void everyModGetsItsOwnTagBack() {
        NBTTagCompound ic2 = old(1234.5);
        LegacyItemData.migrate(ic2, "ic2");
        assertEquals(1234.5, ic2.getDouble("charge"));
        assertTrue(ic2.hasKey("charge", 6));
        assertFalse(ic2.hasKey("UnifiedFlux"));

        NBTTagCompound gc = old(15000);
        LegacyItemData.migrate(gc, "galacticraftcore");
        assertTrue(gc.hasKey("electricity", 5));
        assertEquals(15000f, gc.getFloat("electricity"));

        NBTTagCompound gt = old(100000);
        LegacyItemData.migrate(gt, "gregtech");
        assertTrue(gt.hasKey("Charge", 4));
        assertEquals(100000, gt.getLong("Charge"));
    }

    @Test void mekanismChargeLivesInItsDataMap() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("mekData", old(2_000_000));
        LegacyItemData.migrate(tag, (net.minecraft.item.Item) null);
        assertEquals(2_000_000, tag.getCompoundTag("mekData").getDouble("energyStored"));
        assertFalse(tag.hasKey("charge"));
        assertFalse(tag.getCompoundTag("mekData").hasKey("UnifiedFlux"));
    }

    @Test void hugeChargesSurvive() {
        NBTTagCompound flux = new NBTTagCompound();
        flux.setByteArray("FluxBig", BigInteger.TEN.pow(30).toByteArray());
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("UnifiedFlux", flux);
        LegacyItemData.migrate(tag, "icwth");
        assertEquals(1e24, tag.getDouble("charge"));
    }

    @Test void otherItemsAreLeftAlone() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setDouble("charge", 5);
        NBTTagCompound before = tag.copy();
        LegacyItemData.migrate(tag, (net.minecraft.item.Item) null);
        assertEquals(before, tag);
    }
}

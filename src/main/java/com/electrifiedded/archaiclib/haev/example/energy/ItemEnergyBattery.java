package com.electrifiedded.archaiclib.haev.example.energy;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import com.electrifiedded.archaiclib.haev.api.energy.item.EnergyItems;
import com.electrifiedded.archaiclib.haev.api.energy.item.IEnergyItem;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.capabilities.ICapabilityProvider;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/**
 * Example energy item: a battery that carries HellYeah {@link Energy} in its stack NBT. Place it in
 * an {@link TileEnergyCell}'s charge slot to fill it, or its discharge slot to drain it into the
 * grid. Shows a live charge readout in its tooltip and a durability-style charge bar.
 *
 * <p>1M HE capacity, unlimited per-transfer throughput (the cell throttles the actual rate).
 */
public class ItemEnergyBattery extends Item implements IEnergyItem {

    private static final Energy CAPACITY = Energy.of(1_000_000L);

    public ItemEnergyBattery() {
        setRegistryName(Tags.MOD_ID, "energy_battery");
        setTranslationKey(Tags.MOD_ID + ".energy_battery");
        setMaxStackSize(1);
    }

    @Nonnull
    @Override
    public Energy getEnergyCapacity(@Nonnull ItemStack stack) {
        return CAPACITY;
    }

    // --- attach the capability to every stack ---

    @Nullable
    @Override
    public ICapabilityProvider initCapabilities(ItemStack stack, @Nullable NBTTagCompound nbt) {
        return EnergyItems.provider(stack, this);
    }

    // --- charge bar (vanilla durability-style) ---

    @Override
    public boolean showDurabilityBar(ItemStack stack) {
        return EnergyItems.getStored(stack).isPositive();
    }

    @Override
    public double getDurabilityForDisplay(ItemStack stack) {
        return 1.0 - EnergyItems.getChargeFraction(stack); // vanilla: 0 = full bar
    }

    @Override
    public void addInformation(ItemStack stack, @Nullable net.minecraft.world.World world,
                               List<String> tooltip, net.minecraft.client.util.ITooltipFlag flag) {
        tooltip.add(EnergyItems.getStored(stack).toDisplayString() + " / " + CAPACITY.toDisplayString() + " HE");
    }
}

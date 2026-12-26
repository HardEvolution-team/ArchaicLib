package com.electrifiedded.archaiclib.haev.api.energy.item;

import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import net.minecraft.item.ItemStack;

import javax.annotation.Nonnull;

/**
 * Implemented by an {@code Item} (or {@code ItemBlock}) that holds HellYeah energy — batteries,
 * powered tools, charged upgrades. Declares the per-item definition (capacity, throughput, whether
 * it can be charged/discharged); the actual charge lives in the stack via {@link ItemEnergyStorage}.
 *
 * <p>An item implementing this should also attach the capability, easiest via
 * {@link EnergyItems#provider(ItemStack, IEnergyItem)} from {@code Item#initCapabilities}.
 */
public interface IEnergyItem {

    /** Maximum energy a stack of this item can hold. May be {@link Energy#MAX}. */
    @Nonnull
    Energy getEnergyCapacity(@Nonnull ItemStack stack);

    /** Max energy that can be pushed into the item per transfer. Default: unlimited. */
    @Nonnull
    default Energy getMaxReceive(@Nonnull ItemStack stack) {
        return Energy.MAX;
    }

    /** Max energy that can be pulled out of the item per transfer. Default: unlimited. */
    @Nonnull
    default Energy getMaxExtract(@Nonnull ItemStack stack) {
        return Energy.MAX;
    }

    /** Whether this item accepts charge (a chargeable battery). */
    default boolean canCharge(@Nonnull ItemStack stack) {
        return true;
    }

    /** Whether this item gives energy up (an item usable in a discharge slot). */
    default boolean canDischarge(@Nonnull ItemStack stack) {
        return true;
    }
}

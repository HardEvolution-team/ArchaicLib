package com.electrifiedded.archaiclib.haev.api.energy.item;

import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyStorage;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import javax.annotation.Nonnull;

/**
 * An {@link EnergyStorage} whose stored amount lives in the backing {@link ItemStack}'s NBT, so a
 * battery item carries its charge with it — across inventories, drops and world saves — without a
 * separate data store. Capacity/throughput come from construction (the item's definition); only
 * the current charge is per-stack.
 *
 * <p>The stored amount is read from and written to the stack tag key {@value #KEY} on every
 * access/mutation, so multiple providers over the same stack always agree.
 */
public final class ItemEnergyStorage extends EnergyStorage {

    private static final String KEY = "HellYeahEnergy";

    private final ItemStack stack;

    public ItemEnergyStorage(@Nonnull ItemStack stack, @Nonnull Energy capacity,
                             @Nonnull Energy maxReceive, @Nonnull Energy maxExtract) {
        super(capacity, maxReceive, maxExtract);
        this.stack = stack;
        this.stored = readStack();
    }

    private Energy readStack() {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag != null && tag.hasKey(KEY)) {
            return Energy.parse(tag.getString(KEY));
        }
        return Energy.ZERO;
    }

    private void writeStack() {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            tag = new NBTTagCompound();
            stack.setTagCompound(tag);
        }
        tag.setString(KEY, stored.toStorageString());
    }

    @Nonnull
    @Override
    public Energy getStored() {
        // Re-read in case another provider mutated the same stack.
        this.stored = readStack();
        return stored;
    }

    @Nonnull
    @Override
    public Energy receive(@Nonnull Energy amount, boolean simulate) {
        this.stored = readStack();
        Energy accepted = super.receive(amount, simulate);
        if (!simulate && accepted.isPositive()) writeStack();
        return accepted;
    }

    @Nonnull
    @Override
    public Energy extract(@Nonnull Energy amount, boolean simulate) {
        this.stored = readStack();
        Energy removed = super.extract(amount, simulate);
        if (!simulate && removed.isPositive()) writeStack();
        return removed;
    }
}

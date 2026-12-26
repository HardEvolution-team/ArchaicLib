package com.electrifiedded.archaiclib.haev.api.energy.item;

import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyCapability;
import com.electrifiedded.archaiclib.haev.api.energy.IHellYeahEnergyStorage;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.INBTSerializable;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Helpers for the item side of the HellYeah energy system: attaching the capability to a stack and
 * querying/charging any stack that carries it.
 */
public final class EnergyItems {

    private EnergyItems() {}

    /**
     * Build the {@link ICapabilityProvider} to return from {@code Item#initCapabilities(ItemStack,
     * NBTTagCompound)}. Wraps an {@link ItemEnergyStorage} sized from the {@link IEnergyItem}
     * definition, so the stack exposes {@link EnergyCapability#ENERGY}.
     */
    public static ICapabilityProvider provider(@Nonnull ItemStack stack, @Nonnull IEnergyItem def) {
        return new Provider(stack, def);
    }

    /** The energy capability on a stack, or {@code null} if it carries none. */
    @Nullable
    public static IHellYeahEnergyStorage storageOf(@Nonnull ItemStack stack) {
        if (stack.isEmpty() || EnergyCapability.ENERGY == null) return null;
        return stack.getCapability(EnergyCapability.ENERGY, null);
    }

    /** True if the stack exposes the HellYeah energy capability. */
    public static boolean isEnergyItem(@Nonnull ItemStack stack) {
        return storageOf(stack) != null;
    }

    /** Current charge of a stack (ZERO if it carries no energy capability). */
    @Nonnull
    public static Energy getStored(@Nonnull ItemStack stack) {
        IHellYeahEnergyStorage s = storageOf(stack);
        return s == null ? Energy.ZERO : s.getStored();
    }

    /** Charge fraction 0..1 for a progress bar; unbounded-capacity items report 0. */
    public static double getChargeFraction(@Nonnull ItemStack stack) {
        IHellYeahEnergyStorage s = storageOf(stack);
        if (s == null) return 0;
        Energy cap = s.getCapacity();
        if (cap.isUnbounded() || cap.isZero()) return 0;
        return Math.min(1.0, s.getStored().toDouble() / cap.toDouble());
    }

    /** Whether a stack can currently accept charge (is an energy item that can receive and isn't full). */
    public static boolean canCharge(@Nonnull ItemStack stack) {
        IHellYeahEnergyStorage s = storageOf(stack);
        return s != null && s.canReceive() && s.receive(Energy.MAX, true).isPositive();
    }

    /** Whether a stack can currently be discharged (is an energy item that can extract and isn't empty). */
    public static boolean canDischarge(@Nonnull ItemStack stack) {
        IHellYeahEnergyStorage s = storageOf(stack);
        return s != null && s.canExtract() && s.extract(Energy.MAX, true).isPositive();
    }

    // ------------------------------------------------------------------

    /** Capability provider backing a single energy-item stack. */
    private static final class Provider implements ICapabilityProvider, INBTSerializable<NBTBase> {
        private final ItemEnergyStorage storage;

        Provider(ItemStack stack, IEnergyItem def) {
            this.storage = new ItemEnergyStorage(stack,
                    def.getEnergyCapacity(stack),
                    def.canCharge(stack) ? def.getMaxReceive(stack) : Energy.ZERO,
                    def.canDischarge(stack) ? def.getMaxExtract(stack) : Energy.ZERO);
            this.storage.setCanReceive(def.canCharge(stack));
            this.storage.setCanExtract(def.canDischarge(stack));
        }

        @Override
        public boolean hasCapability(@Nonnull Capability<?> cap, @Nullable EnumFacing side) {
            return cap == EnergyCapability.ENERGY;
        }

        @Nullable
        @Override
        public <T> T getCapability(@Nonnull Capability<T> cap, @Nullable EnumFacing side) {
            return cap == EnergyCapability.ENERGY ? EnergyCapability.ENERGY.cast(storage) : null;
        }

        // The charge lives in the stack's own tag (ItemEnergyStorage), so nothing extra to persist
        // here; these satisfy Forge's provider serialization contract harmlessly.
        @Override public NBTBase serializeNBT() { return new NBTTagString(storage.getStored().toStorageString()); }
        @Override public void deserializeNBT(NBTBase nbt) { /* stored in stack tag */ }
    }
}

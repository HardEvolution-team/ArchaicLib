package com.electrifiedded.archaiclib.haev.api.multiblock.impl;

import net.minecraft.item.ItemStack;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/**
 * Combined capability views over a multiblock's part capabilities. Each view holds
 * <b>references</b> to the parts' own capability instances and delegates to them — no data
 * is copied per tick (requirement §1.1). The controller rebuilds these views only when the
 * structure (re)forms, so the reference list changes exactly when the parts do.
 */
public final class CombinedCapabilities {

    private CombinedCapabilities() {}

    /** Item view: concatenates the slot spaces of the backing handlers. */
    public static final class Items implements IItemHandler {
        private final List<IItemHandler> parts;
        private final int[] base; // cumulative slot offsets
        private final int total;

        public Items(List<IItemHandler> parts) {
            this.parts = parts;
            this.base = new int[parts.size()];
            int acc = 0;
            for (int i = 0; i < parts.size(); i++) {
                base[i] = acc;
                acc += parts.get(i).getSlots();
            }
            this.total = acc;
        }

        private int handlerFor(int slot) {
            for (int i = base.length - 1; i >= 0; i--) if (slot >= base[i]) return i;
            return -1;
        }

        @Override public int getSlots() { return total; }

        @Nonnull @Override public ItemStack getStackInSlot(int slot) {
            int h = handlerFor(slot);
            return h < 0 ? ItemStack.EMPTY : parts.get(h).getStackInSlot(slot - base[h]);
        }

        @Nonnull @Override public ItemStack insertItem(int slot, @Nonnull ItemStack stack, boolean simulate) {
            int h = handlerFor(slot);
            return h < 0 ? stack : parts.get(h).insertItem(slot - base[h], stack, simulate);
        }

        @Nonnull @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            int h = handlerFor(slot);
            return h < 0 ? ItemStack.EMPTY : parts.get(h).extractItem(slot - base[h], amount, simulate);
        }

        @Override public int getSlotLimit(int slot) {
            int h = handlerFor(slot);
            return h < 0 ? 0 : parts.get(h).getSlotLimit(slot - base[h]);
        }
    }

    /** Fluid view: fills into the first accepting tank, drains from any. */
    public static final class Fluids implements IFluidHandler {
        private final List<IFluidHandler> parts;

        public Fluids(List<IFluidHandler> parts) { this.parts = parts; }

        @Override public IFluidTankProperties[] getTankProperties() {
            java.util.List<IFluidTankProperties> all = new java.util.ArrayList<>();
            for (IFluidHandler h : parts) java.util.Collections.addAll(all, h.getTankProperties());
            return all.toArray(new IFluidTankProperties[0]);
        }

        @Override public int fill(FluidStack resource, boolean doFill) {
            if (resource == null) return 0;
            int filled = 0;
            FluidStack remaining = resource.copy();
            for (IFluidHandler h : parts) {
                int f = h.fill(remaining, doFill);
                filled += f;
                remaining.amount -= f;
                if (remaining.amount <= 0) break;
            }
            return filled;
        }

        @Nullable @Override public FluidStack drain(FluidStack resource, boolean doDrain) {
            if (resource == null) return null;
            FluidStack out = null;
            FluidStack want = resource.copy();
            for (IFluidHandler h : parts) {
                FluidStack d = h.drain(want, doDrain);
                if (d == null) continue;
                if (out == null) out = d.copy(); else out.amount += d.amount;
                want.amount -= d.amount;
                if (want.amount <= 0) break;
            }
            return out;
        }

        @Nullable @Override public FluidStack drain(int maxDrain, boolean doDrain) {
            FluidStack out = null;
            int remaining = maxDrain;
            for (IFluidHandler h : parts) {
                FluidStack d = h.drain(remaining, doDrain);
                if (d == null) continue;
                if (out == null) { out = d.copy(); } else if (d.isFluidEqual(out)) { out.amount += d.amount; } else { continue; }
                remaining -= d.amount;
                if (remaining <= 0) break;
            }
            return out;
        }
    }

    /** Energy view: distributes receive/extract across parts, sums stored/capacity. */
    public static final class Energy implements IEnergyStorage {
        private final List<IEnergyStorage> parts;

        public Energy(List<IEnergyStorage> parts) { this.parts = parts; }

        @Override public int receiveEnergy(int maxReceive, boolean simulate) {
            int received = 0;
            for (IEnergyStorage e : parts) {
                received += e.receiveEnergy(maxReceive - received, simulate);
                if (received >= maxReceive) break;
            }
            return received;
        }

        @Override public int extractEnergy(int maxExtract, boolean simulate) {
            int extracted = 0;
            for (IEnergyStorage e : parts) {
                extracted += e.extractEnergy(maxExtract - extracted, simulate);
                if (extracted >= maxExtract) break;
            }
            return extracted;
        }

        @Override public int getEnergyStored() {
            long sum = 0;
            for (IEnergyStorage e : parts) sum += e.getEnergyStored();
            return (int) Math.min(Integer.MAX_VALUE, sum);
        }

        @Override public int getMaxEnergyStored() {
            long sum = 0;
            for (IEnergyStorage e : parts) sum += e.getMaxEnergyStored();
            return (int) Math.min(Integer.MAX_VALUE, sum);
        }

        @Override public boolean canExtract() {
            for (IEnergyStorage e : parts) if (e.canExtract()) return true;
            return false;
        }

        @Override public boolean canReceive() {
            for (IEnergyStorage e : parts) if (e.canReceive()) return true;
            return false;
        }
    }
}

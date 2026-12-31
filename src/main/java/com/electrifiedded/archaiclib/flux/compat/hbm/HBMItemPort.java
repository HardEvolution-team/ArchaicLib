package com.electrifiedded.archaiclib.flux.compat.hbm;

import api.hbm.energy.IBatteryItem;
import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.core.ItemPorts;
import net.minecraft.item.ItemStack;

/** Batteries and powered items of NTM. The rates decide whether an item can be charged or drained at all. */
public record HBMItemPort(ItemStack stack, IBatteryItem item) implements FluxForgeStorage {

    public static void init() {
        ItemPorts.add(item -> item instanceof IBatteryItem, stack -> new HBMItemPort(stack, (IBatteryItem) stack.getItem()));
    }

    @Override public boolean canReceive() { return stack.getCount() == 1 && item.getChargeRate() > 0; }
    @Override public boolean canExtract() { return stack.getCount() == 1 && item.getDischargeRate() > 0; }

    @Override public long receiveFlux(long amount, boolean simulate) {
        if (!canReceive()) return 0;
        long he = Math.min(FluxUnit.HYEU.fromQuanta(amount), item.getMaxCharge() - item.getCharge(stack));
        if (he <= 0) return 0;
        if (!simulate) item.chargeBattery(stack, he);
        return FluxUnit.HYEU.toQuanta(he);
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        if (!canExtract()) return 0;
        long he = Math.min(FluxUnit.HYEU.fromQuanta(amount), item.getCharge(stack));
        if (he <= 0) return 0;
        if (!simulate) item.dischargeBattery(stack, he);
        return FluxUnit.HYEU.toQuanta(he);
    }

    @Override public long getStored() { return FluxUnit.HYEU.toQuanta(item.getCharge(stack)); }
    @Override public long getCapacity() { return FluxUnit.HYEU.toQuanta(item.getMaxCharge()); }
}

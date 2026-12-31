package com.electrifiedded.archaiclib.flux.compat.galacticraft;

import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.core.ItemPorts;
import micdoodle8.mods.galacticraft.core.energy.item.ItemElectricBase;
import net.minecraft.item.ItemStack;

/** Batteries and electric gear of Galacticraft and its addons. */
public record GCItemPort(ItemStack stack, ItemElectricBase item) implements FluxForgeStorage {

    public static void init() {
        ItemPorts.add(item -> item instanceof ItemElectricBase, stack -> new GCItemPort(stack, (ItemElectricBase) stack.getItem()));
    }

    @Override public boolean canReceive() { return stack.getCount() == 1; }
    @Override public boolean canExtract() { return stack.getCount() == 1; }

    @Override public long receiveFlux(long amount, boolean simulate) {
        if (amount <= 0 || !canReceive()) return 0;
        float stored = item.getElectricityStored(stack);
        long accepted = Math.min(amount, FluxMath.quantaLong(item.getMaxElectricityStored(stack) - stored));
        if (!simulate && accepted > 0) item.setElectricity(stack, stored + (float) FluxMath.hyeu(accepted));
        return accepted;
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        if (amount <= 0 || !canExtract()) return 0;
        float stored = item.getElectricityStored(stack);
        long taken = Math.min(amount, FluxMath.quantaLong(stored));
        if (!simulate && taken > 0) item.setElectricity(stack, stored - (float) FluxMath.hyeu(taken));
        return taken;
    }

    @Override public long getStored() { return FluxMath.quantaLong(item.getElectricityStored(stack)); }
    @Override public long getCapacity() { return FluxMath.quantaLong(item.getMaxElectricityStored(stack)); }
}

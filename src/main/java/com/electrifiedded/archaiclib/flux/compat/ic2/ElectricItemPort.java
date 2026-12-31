package com.electrifiedded.archaiclib.flux.compat.ic2;

import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxMath;
import ic2.api.item.ElectricItem;
import ic2.api.item.IElectricItem;
import net.minecraft.item.ItemStack;

/** An IC2 electric item, from IC2 or any addon, as an energy storage. */
public record ElectricItemPort(ItemStack stack) implements FluxForgeStorage {
    @Override public long receiveFlux(long amount, boolean simulate) {
        if (amount <= 0 || !canReceive()) return 0;
        return Math.min(amount, FluxMath.quantaLong(
                ElectricItem.manager.charge(stack, FluxMath.hyeu(amount), Integer.MAX_VALUE, true, simulate)));
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        if (amount <= 0 || !canExtract()) return 0;
        return Math.min(amount, FluxMath.quantaLong(
                ElectricItem.manager.discharge(stack, FluxMath.hyeu(amount), Integer.MAX_VALUE, true, true, simulate)));
    }

    @Override public long getStored() { return stack.isEmpty() ? 0 : FluxMath.quantaLong(ElectricItem.manager.getCharge(stack)); }
    @Override public long getCapacity() { return stack.isEmpty() ? 0 : FluxMath.quantaLong(ElectricItem.manager.getMaxCharge(stack)); }
    @Override public boolean canReceive() { return !stack.isEmpty() && ElectricItem.manager != null; }

    @Override public boolean canExtract() {
        // A plain item says so itself; a special one answers through its manager.
        return canReceive() && (!(stack.getItem() instanceof IElectricItem item) || item.canProvideEnergy(stack));
    }
}

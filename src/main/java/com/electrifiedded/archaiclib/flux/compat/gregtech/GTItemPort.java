package com.electrifiedded.archaiclib.flux.compat.gregtech;

import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.core.ItemPorts;
import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IElectricItem;
import net.minecraft.item.ItemStack;

/** Batteries and tools of GregTech. */
public record GTItemPort(IElectricItem item) implements FluxForgeStorage {

    public static void init() {
        ItemPorts.add(item -> item.getRegistryName() != null && item.getRegistryName().getNamespace().equals("gregtech"), GTItemPort::open);
    }

    private static GTItemPort open(ItemStack stack) {
        IElectricItem item = stack.getCapability(GregtechCapabilities.CAPABILITY_ELECTRIC_ITEM, null);
        return item == null ? null : new GTItemPort(item);
    }

    @Override public long receiveFlux(long amount, boolean simulate) {
        return amount <= 0 ? 0 : FluxUnit.HYEU.toQuanta(item.charge(FluxUnit.HYEU.fromQuanta(amount), Integer.MAX_VALUE, true, simulate));
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        return amount <= 0 || !canExtract() ? 0
                : FluxUnit.HYEU.toQuanta(item.discharge(FluxUnit.HYEU.fromQuanta(amount), Integer.MAX_VALUE, true, true, simulate));
    }

    @Override public long getStored() { return FluxUnit.HYEU.toQuanta(item.getCharge()); }
    @Override public long getCapacity() { return FluxUnit.HYEU.toQuanta(item.getMaxCharge()); }
    @Override public boolean canReceive() { return item.chargeable(); }
    @Override public boolean canExtract() { return item.canProvideChargeExternally(); }
}

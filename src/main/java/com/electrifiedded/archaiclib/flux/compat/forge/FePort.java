package com.electrifiedded.archaiclib.flux.compat.forge;

import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.api.FluxUtil;
import net.minecraftforge.energy.IEnergyStorage;

/** Any Forge Energy storage seen as Flux. Moves whole units, so nothing is rounded away. */
public record FePort(IEnergyStorage fe) implements FluxForgeStorage {
    @Override public long receiveFlux(long amount, boolean simulate) {
        int units = FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(amount));
        return units == 0 ? 0 : FluxUnit.HYEU.toQuanta(fe.receiveEnergy(units, simulate));
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        int units = FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(amount));
        return units == 0 ? 0 : FluxUnit.HYEU.toQuanta(fe.extractEnergy(units, simulate));
    }

    @Override public int receiveEnergy(int amount, boolean simulate) { return fe.receiveEnergy(amount, simulate); }
    @Override public int extractEnergy(int amount, boolean simulate) { return fe.extractEnergy(amount, simulate); }
    @Override public int getEnergyStored() { return fe.getEnergyStored(); }
    @Override public int getMaxEnergyStored() { return fe.getMaxEnergyStored(); }
    @Override public long getStored() { return FluxUnit.HYEU.toQuanta(fe.getEnergyStored()); }
    @Override public long getCapacity() { return FluxUnit.HYEU.toQuanta(fe.getMaxEnergyStored()); }
    @Override public boolean canReceive() { return fe.canReceive(); }
    @Override public boolean canExtract() { return fe.canExtract(); }
}

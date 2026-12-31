package com.electrifiedded.archaiclib.flux.api;

import net.minecraftforge.energy.IEnergyStorage;

/**
 * An {@link IFluxStorage} that is also a Forge Energy storage. FE only knows whole {@code int} units,
 * so each call is probed first and then repeated with the whole part: no fraction is lost or created.
 */
public interface FluxForgeStorage extends IFluxStorage, IEnergyStorage {

    @Override boolean canReceive();

    @Override boolean canExtract();

    @Override
    default int receiveEnergy(int amount, boolean simulate) {
        if (amount <= 0 || !canReceive()) return 0;
        long whole = FluxUnit.HYEU.fromQuanta(receiveFlux(FluxUnit.HYEU.toQuanta(amount), true));
        if (!simulate && whole > 0) whole = FluxUnit.HYEU.fromQuanta(receiveFlux(FluxUnit.HYEU.toQuanta(whole), false));
        return FluxUtil.toInt(whole);
    }

    @Override
    default int extractEnergy(int amount, boolean simulate) {
        if (amount <= 0 || !canExtract()) return 0;
        long whole = FluxUnit.HYEU.fromQuanta(extractFlux(FluxUnit.HYEU.toQuanta(amount), true));
        if (!simulate && whole > 0) whole = FluxUnit.HYEU.fromQuanta(extractFlux(FluxUnit.HYEU.toQuanta(whole), false));
        return FluxUtil.toInt(whole);
    }

    @Override default int getEnergyStored() { return FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(getStored())); }

    @Override default int getMaxEnergyStored() { return FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(getCapacity())); }
}

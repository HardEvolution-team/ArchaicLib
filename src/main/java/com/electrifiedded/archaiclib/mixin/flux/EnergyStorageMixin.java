package com.electrifiedded.archaiclib.mixin.flux;

import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.api.FluxUtil;
import com.electrifiedded.archaiclib.flux.api.IFluxStorage;
import net.minecraftforge.energy.EnergyStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Makes Forge's stock storage, the base class of most FE mods, a native {@link IFluxStorage}. Everything goes
 * through its public methods, so limits, dirty marks and sync that subclasses add there keep working.
 */
@Mixin(value = EnergyStorage.class, remap = false)
public abstract class EnergyStorageMixin implements IFluxStorage {
    @Shadow public abstract int receiveEnergy(int maxReceive, boolean simulate);
    @Shadow public abstract int extractEnergy(int maxExtract, boolean simulate);
    @Shadow public abstract int getEnergyStored();
    @Shadow public abstract int getMaxEnergyStored();

    @Override
    public long receiveFlux(long amount, boolean simulate) {
        int units = FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(amount));
        return units == 0 ? 0 : FluxUnit.HYEU.toQuanta(receiveEnergy(units, simulate));
    }

    @Override
    public long extractFlux(long amount, boolean simulate) {
        int units = FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(amount));
        return units == 0 ? 0 : FluxUnit.HYEU.toQuanta(extractEnergy(units, simulate));
    }

    @Override public long getStored() { return FluxUnit.HYEU.toQuanta(getEnergyStored()); }

    @Override public long getCapacity() { return FluxUnit.HYEU.toQuanta(getMaxEnergyStored()); }

    // canReceive() and canExtract() are EnergyStorage's own methods.
}

package com.electrifiedded.archaiclib.flux.compat.mekanism;

import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.api.IFluxStorage;
import mekanism.api.energy.IStrictEnergyAcceptor;
import mekanism.api.energy.IStrictEnergyOutputter;
import mekanism.api.energy.IStrictEnergyStorage;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;

/**
 * One side of a Mekanism block, original or CE, through Mekanism's public API. Not offered as Forge Energy:
 * Mekanism has its own FE side, with its own config switches, and it already counts 1:1.
 */
public record MekPort(IStrictEnergyStorage storage, IStrictEnergyAcceptor input, @Nullable IStrictEnergyOutputter output,
                      @Nullable EnumFacing side) implements IFluxStorage {

    @Nullable
    public static MekPort find(TileEntity tile, @Nullable EnumFacing side) {
        if (!(tile instanceof IStrictEnergyStorage storage) || !(tile instanceof IStrictEnergyAcceptor input)) return null;
        MekPort port = new MekPort(storage, input, tile instanceof IStrictEnergyOutputter o ? o : null, side);
        return port.canReceive() || port.canExtract() ? port : null;
    }

    @Override public boolean canReceive() { return input.canReceiveEnergy(side); }
    @Override public boolean canExtract() { return output != null && output.canOutputEnergy(side); }

    @Override public long receiveFlux(long amount, boolean simulate) {
        return amount <= 0 || !canReceive() ? 0 : Math.min(amount, FluxMath.quantaLong(input.acceptEnergy(side, FluxMath.hyeu(amount), simulate)));
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        return amount <= 0 || !canExtract() ? 0 : Math.min(amount, FluxMath.quantaLong(output.pullEnergy(side, FluxMath.hyeu(amount), simulate)));
    }

    @Override public long getStored() { return FluxMath.quantaLong(storage.getEnergy()); }
    @Override public long getCapacity() { return FluxMath.quantaLong(storage.getMaxEnergy()); }
}

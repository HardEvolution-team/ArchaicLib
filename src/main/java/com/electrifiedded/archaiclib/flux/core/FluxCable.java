package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.compat.ic2.CablePort;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

/** Implemented by IC2's own cable: its connection mask, and RF's legacy sided API. CoFH is optional. */
public interface FluxCable {
    int uf$connections();

    /** Recomputes the mask and syncs it if it changed. */
    void uf$refresh();

    private CablePort port(EnumFacing side) { return new CablePort((TileEntity) this, side); }

    default boolean canConnectEnergy(EnumFacing side) { return port(side).canReceive(); }
    default int getEnergyStored(EnumFacing side) { return 0; }
    default int getMaxEnergyStored(EnumFacing side) { return port(side).getMaxEnergyStored(); }
    default int receiveEnergy(EnumFacing side, int amount, boolean simulate) { return port(side).receiveEnergy(amount, simulate); }
}

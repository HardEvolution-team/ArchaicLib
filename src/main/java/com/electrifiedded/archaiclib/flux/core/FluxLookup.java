package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.api.FluxCapabilities;
import com.electrifiedded.archaiclib.flux.api.IFluxStorage;
import com.electrifiedded.archaiclib.flux.api.RfConnection;
import com.electrifiedded.archaiclib.flux.compat.forge.FePort;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;

import javax.annotation.Nullable;

public final class FluxLookup {
    private FluxLookup() {}

    /** The block's own port if it has one, otherwise its Forge Energy side. */
    @Nullable
    public static IFluxStorage get(@Nullable TileEntity tile, @Nullable EnumFacing side) {
        if (tile == null) return null;
        IFluxStorage flux = tile.getCapability(FluxCapabilities.FLUX, side);
        if (flux != null) return flux;
        IEnergyStorage fe = tile.getCapability(CapabilityEnergy.ENERGY, side);
        if (fe == null) return null;
        return fe instanceof IFluxStorage storage ? storage : new FePort(fe);
    }

    /** Whether a cable should show a connection to this side. */
    public static boolean connects(TileEntity tile, EnumFacing side) {
        return get(tile, side) != null || tile instanceof RfConnection rf && rf.canConnectEnergy(side);
    }
}

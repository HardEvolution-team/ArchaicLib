package com.electrifiedded.archaiclib.flux.compat.gregtech;

import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxTier;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.api.ITieredFlux;
import gregtech.api.capability.GregtechCapabilities;
import gregtech.api.capability.IEnergyContainer;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.ICapabilityProvider;

import javax.annotation.Nullable;

/** One side of a GregTech machine. {@code changeEnergy} saves the chunk and notifies the machine. */
public record GTPort(IEnergyContainer energy, @Nullable EnumFacing side) implements ITieredFlux, FluxForgeStorage {

    @Nullable
    public static GTPort find(TileEntity tile, @Nullable EnumFacing side) {
        // Ask the machine, not the tile: GregTech's FE wrapper on tiles would ask us back.
        if (!(tile instanceof IGregTechTileEntity holder)) return null;
        ICapabilityProvider machine = (ICapabilityProvider) (Object) holder.getMetaTileEntity();
        if (machine == null) return null;
        IEnergyContainer energy = machine.getCapability(GregtechCapabilities.CAPABILITY_ENERGY_CONTAINER, side);
        if (energy == null) return null;
        GTPort port = new GTPort(energy, side);
        return port.canReceive() || port.canExtract() ? port : null;
    }

    @Override public boolean canReceive() { return side == null ? energy.getInputVoltage() > 0 : energy.inputsEnergy(side); }
    @Override public boolean canExtract() { return side == null ? energy.getOutputVoltage() > 0 : energy.outputsEnergy(side); }

    @Override public long receiveFlux(long amount, boolean simulate) {
        if (!canReceive()) return 0;
        long eu = Math.min(FluxUnit.HYEU.fromQuanta(amount), energy.getEnergyCanBeInserted());
        if (eu <= 0) return 0;
        return FluxUnit.HYEU.toQuanta(simulate ? eu : energy.changeEnergy(eu));
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        if (!canExtract()) return 0;
        long eu = Math.min(FluxUnit.HYEU.fromQuanta(amount), energy.getEnergyStored());
        if (eu <= 0) return 0;
        return FluxUnit.HYEU.toQuanta(simulate ? eu : -energy.changeEnergy(-eu));
    }

    @Override public long getStored() { return FluxUnit.HYEU.toQuanta(energy.getEnergyStored()); }
    @Override public long getCapacity() { return FluxUnit.HYEU.toQuanta(energy.getEnergyCapacity()); }

    @Override public int getInputTier() { return energy.getInputVoltage() > 0 ? FluxTier.tierOf(energy.getInputVoltage()) : FluxTier.ANY; }
    @Override public int getOutputTier() { return energy.getOutputVoltage() > 0 ? FluxTier.tierOf(energy.getOutputVoltage()) : FluxTier.ANY; }
    @Override public long getInputAmperage() { return energy.getInputAmperage(); }
    @Override public long getOutputAmperage() { return energy.getOutputAmperage(); }

    /** GregTech checks the voltage first and blows the machine up itself. */
    @Override public void onOvervoltage(int tier) { energy.acceptEnergyFromNetwork(side, FluxTier.voltage(tier), 1); }
}

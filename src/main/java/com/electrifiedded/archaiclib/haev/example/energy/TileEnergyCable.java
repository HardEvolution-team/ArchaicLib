package com.electrifiedded.archaiclib.haev.example.energy;

import com.electrifiedded.archaiclib.haev.api.energy.IHellYeahEnergyStorage;
import com.electrifiedded.archaiclib.haev.api.energy.network.IEnergyConnectable;
import com.electrifiedded.archaiclib.haev.api.energy.network.TileEnergyNodeBase;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;

/**
 * Example CONDUIT: a cable that holds no energy of its own but connects neighbours into one grid,
 * so a generator and a distant consumer end up in the same {@link
 * com.electrifiedded.archaiclib.haev.api.energy.network.EnergyNetwork}. Connects on all six faces.
 *
 * <p>Because it stores nothing, {@link #getEnergyStorage} returns {@code null} and the network
 * skips it during distribution — it exists only to extend connectivity.
 */
public class TileEnergyCable extends TileEnergyNodeBase {

    @Override
    public IEnergyConnectable.Role getEnergyRole() {
        return IEnergyConnectable.Role.CONDUIT;
    }

    @Nullable
    @Override
    public IHellYeahEnergyStorage getEnergyStorage(@Nullable EnumFacing side) {
        return null; // pure wire — carries no energy
    }
}

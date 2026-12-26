package com.electrifiedded.archaiclib.haev.api.energy.network;

import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyCapability;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyStorage;
import com.electrifiedded.archaiclib.haev.api.energy.IHellYeahEnergyStorage;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Ready-to-extend tile for a HellYeah energy device. It:
 * <ul>
 *   <li>holds an {@link EnergyStorage} (subclasses size it in the constructor),</li>
 *   <li>exposes it through the {@link EnergyCapability#ENERGY} capability on every side that
 *       {@link #connectsEnergy(EnumFacing)} allows,</li>
 *   <li>registers with / unregisters from {@link EnergyNetworkManager} automatically on
 *       load / invalidate / chunk-unload, so it joins a grid the moment it's placed,</li>
 *   <li>persists its energy to NBT.</li>
 * </ul>
 *
 * <p>Override {@link #getEnergyRole()} to be a {@code SOURCE} (generator), {@code SINK}
 * (consumer) or leave the default {@code STORAGE} (battery). Override
 * {@link #connectsEnergy(EnumFacing)} to restrict which faces connect.
 */
public abstract class TileEnergyStorageBase extends TileEnergyNodeBase {

    protected final EnergyStorage energy;

    protected TileEnergyStorageBase(@Nonnull EnergyStorage energy) {
        this.energy = energy;
    }

    /** Convenience: a bounded battery with the given capacity and unlimited throughput. */
    protected TileEnergyStorageBase(@Nonnull Energy capacity) {
        this(new EnergyStorage(capacity));
    }

    public EnergyStorage getEnergy() {
        return energy;
    }

    // --- IEnergyConnectable ---

    @Nullable
    @Override
    public IHellYeahEnergyStorage getEnergyStorage(@Nullable EnumFacing side) {
        return (side == null || connectsEnergy(side)) ? energy : null;
    }

    // Role/connectsEnergy inherited defaults: STORAGE, connects on all sides. Override as needed.

    // --- capability ---

    @Override
    public boolean hasCapability(@Nonnull Capability<?> cap, @Nullable EnumFacing side) {
        if (cap == EnergyCapability.ENERGY) {
            return side == null || connectsEnergy(side);
        }
        return super.hasCapability(cap, side);
    }

    @Nullable
    @Override
    public <T> T getCapability(@Nonnull Capability<T> cap, @Nullable EnumFacing side) {
        if (cap == EnergyCapability.ENERGY && (side == null || connectsEnergy(side))) {
            return EnergyCapability.ENERGY.cast(energy);
        }
        return super.getCapability(cap, side);
    }

    // Network registration lifecycle is handled by TileEnergyNodeBase.

    // --- NBT ---

    @Nonnull
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        c.setTag("hellyeahEnergy", energy.serializeNBT());
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        if (c.hasKey("hellyeahEnergy")) {
            energy.deserializeNBT(c.getCompoundTag("hellyeahEnergy"));
        }
    }
}

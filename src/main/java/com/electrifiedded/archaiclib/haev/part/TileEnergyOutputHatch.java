package com.electrifiedded.archaiclib.haev.part;

import ic2.api.energy.tile.IEnergyAcceptor;
import ic2.api.energy.tile.IEnergySource;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;

/**
 * Energy OUTPUT hatch: an IC2 {@link IEnergySource} that emits EU from its buffer into the
 * grid. The controller fills this buffer via {@link #fillBuffer(double)} with the multiblock's
 * generated energy; IC2's EnergyNet pulls it out through {@link #getOfferedEnergy()}.
 */
public class TileEnergyOutputHatch extends TileEnergyHatch implements IEnergySource, ITickable, com.electrifiedded.archaiclib.haev.api.multiblock.IEnergyOutputPart {

    public TileEnergyOutputHatch() {
        super(3, 100_000, 2048);
    }

    /** For subclasses (e.g. quantum) that want bigger tier/buffer/transfer. */
    protected TileEnergyOutputHatch(int tier, double capacity, double transferRate) {
        super(tier, capacity, transferRate);
    }

    @Override
    public double getFreeSpace() {
        return capacity - buffer;
    }

    @Override
    public boolean emitsEnergyTo(IEnergyAcceptor receiver, EnumFacing side) {
        return side == frontFacing(); // emit only through the front (overlay) face
    }

    @Override
    public double getOfferedEnergy() {
        return Math.min(buffer, transferRate);
    }

    @Override
    public void drawEnergy(double amount) {
        buffer = Math.max(0, buffer - amount);
    }

    @Override
    public int getSourceTier() {
        return tier;
    }

    @Override
    public void update() {
        // No active logic needed; EnergyNet polls getOfferedEnergy()/drawEnergy() each tick.
    }
}

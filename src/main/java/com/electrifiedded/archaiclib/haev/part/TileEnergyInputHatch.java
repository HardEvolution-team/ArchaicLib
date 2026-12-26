package com.electrifiedded.archaiclib.haev.part;

import ic2.api.energy.tile.IEnergyEmitter;
import ic2.api.energy.tile.IEnergySink;
import net.minecraft.util.EnumFacing;

/**
 * Energy INPUT hatch: an IC2 {@link IEnergySink} that accepts EU from cables/generators into
 * its buffer. The controller drains this buffer via {@link #drainBuffer(double)} to power the
 * multiblock. Default demo tier/capacity; adjust per your block if you register more.
 */
public class TileEnergyInputHatch extends TileEnergyHatch implements IEnergySink, com.electrifiedded.archaiclib.haev.api.multiblock.IEnergyInputPart {

    public TileEnergyInputHatch() {
        // tier 3 (HV), 100k EU buffer, 2048 EU/t transfer — reasonable demo defaults.
        super(3, 100_000, 2048);
    }

    /** For subclasses (e.g. quantum) that want bigger tier/buffer/transfer. */
    protected TileEnergyInputHatch(int tier, double capacity, double transferRate) {
        super(tier, capacity, transferRate);
    }

    @Override
    public boolean acceptsEnergyFrom(IEnergyEmitter emitter, EnumFacing side) {
        return side == frontFacing(); // accept only through the front (overlay) face
    }

    @Override
    public double getDemandedEnergy() {
        return Math.max(0, capacity - buffer);
    }

    @Override
    public int getSinkTier() {
        return tier;
    }

    @Override
    public double injectEnergy(EnumFacing directionFrom, double amount, double voltage) {
        double space = capacity - buffer;
        double accepted = Math.min(space, amount);
        buffer += accepted;
        return amount - accepted; // return the leftover IC2 couldn't push in
    }
}

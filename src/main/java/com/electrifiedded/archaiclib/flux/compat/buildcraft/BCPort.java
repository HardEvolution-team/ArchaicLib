package com.electrifiedded.archaiclib.flux.compat.buildcraft;

import buildcraft.api.mj.IMjPassiveProvider;
import buildcraft.api.mj.IMjReadable;
import buildcraft.api.mj.IMjReceiver;
import buildcraft.api.mj.MjAPI;
import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;

/**
 * One side of a block that speaks Minecraft Joules. A micro-MJ is exactly one quantum. A side with a bare
 * connector, such as a plain power pipe, moves nothing by itself, but lets cables of other mods connect to it.
 */
public record BCPort(@Nullable IMjReceiver input, @Nullable IMjPassiveProvider output, @Nullable IMjReadable level) implements FluxForgeStorage {

    @Nullable
    public static BCPort find(TileEntity tile, @Nullable EnumFacing side) {
        IMjReceiver input = tile.getCapability(MjAPI.CAP_RECEIVER, side);
        IMjPassiveProvider output = tile.getCapability(MjAPI.CAP_PASSIVE_PROVIDER, side);
        return input == null && output == null && tile.getCapability(MjAPI.CAP_CONNECTOR, side) == null ? null : new BCPort(input, output, tile.getCapability(MjAPI.CAP_READABLE, side));
    }

    @Override public boolean canReceive() { return input != null && input.canReceive(); }
    @Override public boolean canExtract() { return output != null; }

    @Override public long receiveFlux(long amount, boolean simulate) {
        if (amount <= 0 || !canReceive()) return 0;
        // MJ batteries take a whole packet even when it does not fit, so never send more than was asked for.
        long offer = Math.min(amount, input.getPowerRequested());
        return offer <= 0 ? 0 : Math.max(0, offer - input.receivePower(offer, simulate));
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        return amount <= 0 || output == null ? 0 : output.extractPower(0, amount, simulate);
    }

    @Override public long getStored() { return level == null ? 0 : level.getStored(); }
    @Override public long getCapacity() { return level == null ? 0 : level.getCapacity(); }
}

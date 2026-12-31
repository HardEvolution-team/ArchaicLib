package com.electrifiedded.archaiclib.flux.api;

import net.minecraft.util.EnumFacing;

/** Common signatures inherited directly by the optional CoFH APIs. */
public interface RfConnection {
    boolean canConnectEnergy(EnumFacing side);

    interface Receiver extends RfConnection {
        int receiveEnergy(EnumFacing side, int amount, boolean simulate);
    }
}

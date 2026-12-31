package com.electrifiedded.archaiclib.flux.compat.buildcraft;

import com.electrifiedded.archaiclib.flux.core.FluxLookup;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.energy.IEnergyStorage;

/** Called from patched BuildCraft pipes. */
public final class BCPipes {
    private BCPipes() {}

    /** MJ pipes can already feed FE blocks, but never connected to them. */
    public static boolean connects(boolean connected, EnumFacing face, TileEntity tile) {
        return connected || FluxLookup.connects(tile, face.getOpposite());
    }

    /**
     * What a block would take now. BuildCraft guesses it from capacity minus charge, which is zero for cables
     * that do not report a buffer.
     */
    public static int demand(IEnergyStorage fe) {
        return fe.canReceive() ? Math.max(0, fe.receiveEnergy(Integer.MAX_VALUE, true)) : 0;
    }
}

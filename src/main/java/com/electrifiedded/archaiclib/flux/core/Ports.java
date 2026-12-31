package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.FluxModule;
import com.electrifiedded.archaiclib.flux.api.IFluxStorage;
import com.electrifiedded.archaiclib.flux.compat.buildcraft.BCPort;
import com.electrifiedded.archaiclib.flux.compat.gregtech.GTPort;
import com.electrifiedded.archaiclib.flux.compat.hbm.HBMPort;
import com.electrifiedded.archaiclib.flux.compat.ic2.CablePort;
import com.electrifiedded.archaiclib.flux.compat.ic2.IC2Port;
import com.electrifiedded.archaiclib.flux.compat.mekanism.MekPort;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Finds the energy side of blocks whose mods have an energy API of their own. */
public final class Ports {
    private Ports() {}

    @FunctionalInterface
    public interface Finder {
        /** @return the port of this side, or {@code null} if the block has no energy there */
        @Nullable IFluxStorage find(TileEntity tile, @Nullable EnumFacing side);
    }

    private static volatile Finder[] finders = {};

    /** Only classes of installed mods that are switched on are linked. */
    public static void register() {
        List<Finder> list = new ArrayList<>();
        if (FluxModule.unified("ic2", "ic2/")) list.add(CablePort::find);
        if (FluxModule.unified("gregtech", "gregtech/")) list.add(GTPort::find);
        if (FluxModule.unified("mekanism", "mekanism/")) list.add(MekPort::find);
        if (FluxModule.unified("hbm", "com/hbm/")) list.add(HBMPort::find);
        if (FluxModule.unified("buildcraftlib", "buildcraft/")) list.add(BCPort::find);
        // Last: many mods also join IC2's grid, but their own API says more.
        if (FluxModule.unified("ic2", "ic2/")) list.add(IC2Port::find);
        finders = list.toArray(new Finder[0]);
    }

    @Nullable
    public static IFluxStorage find(TileEntity tile, @Nullable EnumFacing side) {
        if (tile instanceof IFluxStorage own) return own;
        for (Finder finder : finders) {
            IFluxStorage port = finder.find(tile, side);
            if (port != null) return port;
        }
        return null;
    }
}

package com.electrifiedded.archaiclib.flux.compat.ic2;

import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.api.FluxUtil;
import com.electrifiedded.archaiclib.flux.core.CableNetwork;
import ic2.api.energy.tile.IEnergyConductor;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;

/**
 * One face of an IC2 cable, from IC2 or any addon. A wire stores nothing and only accepts what it can deliver.
 * The face tells who is sending, so the packet can go to any other block, even one that also emits.
 */
public record CablePort(TileEntity cable, @Nullable EnumFacing side) implements FluxForgeStorage {

    @Nullable
    public static CablePort find(TileEntity tile, @Nullable EnumFacing side) {
        return tile instanceof IEnergyConductor && tile.getWorld() != null && !tile.isInvalid() ? new CablePort(tile, side) : null;
    }

    private long send(long amount, boolean simulate, boolean whole) {
        return CableNetwork.route(cable, side == null ? null : cable.getPos().offset(side), amount, simulate, whole);
    }

    // The grid is server-side; the client only needs to know that the cable connects.
    @Override public boolean canReceive() { return cable.getWorld().isRemote || CableNetwork.live(cable); }
    @Override public boolean canExtract() { return false; }
    @Override public long receiveFlux(long amount, boolean simulate) { return send(amount, simulate, false); }
    @Override public long extractFlux(long amount, boolean simulate) { return 0; }
    @Override public long getStored() { return 0; }
    @Override public long getCapacity() { return FluxMath.quantaLong(((IEnergyConductor) cable).getConductorBreakdownEnergy()); }

    @Override public int receiveEnergy(int amount, boolean simulate) {
        return amount <= 0 ? 0 : FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(send(FluxUnit.HYEU.toQuanta(amount), simulate, true)));
    }
}

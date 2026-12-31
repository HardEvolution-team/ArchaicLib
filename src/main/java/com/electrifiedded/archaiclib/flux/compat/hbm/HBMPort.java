package com.electrifiedded.archaiclib.flux.compat.hbm;

import api.hbm.energy.IEnergyGenerator;
import api.hbm.energy.IEnergyUser;
import com.hbm.lib.ForgeDirection;
import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;

/** One side of a NTM machine. Generators only give, storages do both, everything else only takes. */
public record HBMPort(TileEntity tile, IEnergyUser user) implements FluxForgeStorage {

    @Nullable
    public static HBMPort find(TileEntity tile, @Nullable EnumFacing side) {
        if (!(tile instanceof IEnergyUser user)) return null;
        return side == null || user.canConnect(ForgeDirection.getOrientation(side.getIndex())) ? new HBMPort(tile, user) : null;
    }

    @Override public boolean canReceive() { return !(user instanceof IEnergyGenerator); }
    @Override public boolean canExtract() { return user instanceof IEnergyGenerator || user.isStorage(); }

    @Override public long receiveFlux(long amount, boolean simulate) {
        if (!canReceive()) return 0;
        // The weight is what the machine asks its own network for: 0 for a battery set to output.
        long he = Math.min(Math.min(FluxUnit.HYEU.fromQuanta(amount), user.getTransferWeight()), user.getMaxPower() - user.getPower());
        if (he <= 0) return 0;
        if (!simulate) {
            he -= user.transferPower(he);
            tile.markDirty();
        }
        return FluxUnit.HYEU.toQuanta(he);
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        if (!canExtract()) return 0;
        long he = Math.min(FluxUnit.HYEU.fromQuanta(amount), user.getPower());
        if (he <= 0) return 0;
        if (!simulate) {
            user.setPower(user.getPower() - he);
            tile.markDirty();
        }
        return FluxUnit.HYEU.toQuanta(he);
    }

    @Override public long getStored() { return FluxUnit.HYEU.toQuanta(user.getPower()); }
    @Override public long getCapacity() { return FluxUnit.HYEU.toQuanta(user.getMaxPower()); }
}

package com.electrifiedded.archaiclib.flux.compat.ic2;

import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.api.FluxTier;
import com.electrifiedded.archaiclib.flux.api.ITieredFlux;
import com.electrifiedded.archaiclib.flux.core.IC2Sinks;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.tile.IEnergyConductor;
import ic2.api.energy.tile.IEnergySink;
import ic2.api.energy.tile.IEnergySource;
import ic2.api.energy.tile.IEnergyTile;
import ic2.core.ExplosionIC2;
import ic2.core.block.TileEntityBlock;
import ic2.core.block.comp.Energy;
import ic2.core.init.MainConfig;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/**
 * One side of a block that takes part in IC2's grid, from IC2 itself or any addon.
 *
 * <p>Works through the grid API, so a machine that is switched off, full, or wired on another side behaves
 * exactly as it would for an IC2 cable. The grid node is looked up on every call and never kept.</p>
 */
public record IC2Port(TileEntity tile, @Nullable Energy energy, @Nullable EnumFacing side) implements ITieredFlux, FluxForgeStorage {

    @Nullable
    public static IC2Port find(TileEntity tile, @Nullable EnumFacing side) {
        World world = tile.getWorld();
        if (world == null || tile.isInvalid() || tile instanceof IEnergyConductor) return null;
        Energy energy = tile instanceof TileEntityBlock block ? block.getComponent(Energy.class) : null;
        IC2Port port = new IC2Port(tile, energy, side);
        return port.canReceive() || port.canExtract() ? port : null;
    }

    @Nullable
    private IEnergyTile node() {
        if (energy != null) return energy.getDelegate();
        if (tile.getWorld().isRemote) return tile instanceof IEnergyTile own ? own : null; // the grid is server-side
        IEnergyTile main = EnergyNet.instance.getTile(tile.getWorld(), tile.getPos());
        if (main == null && tile instanceof IEnergyTile own) main = own; // not registered yet
        return main instanceof IEnergyConductor ? null : main;
    }

    /** Multiblocks answer for each of their parts. */
    private IEnergyTile part(IEnergyTile main) {
        if (tile.getWorld().isRemote) return main;
        IEnergyTile part = EnergyNet.instance.getSubTile(tile.getWorld(), tile.getPos());
        return part != null ? part : main;
    }

    // A component knows its faces even before it joins the grid, so pipes connect right after placement.
    @Override public boolean canReceive() {
        if (energy != null) return side == null ? !energy.getSinkDirs().isEmpty() : energy.getSinkDirs().contains(side);
        IEnergyTile main = node();
        return main instanceof IEnergySink && (side == null || IC2Sinks.accepts(part(main), side));
    }

    @Override public boolean canExtract() {
        if (energy != null) return side == null ? !energy.getSourceDirs().isEmpty() : energy.getSourceDirs().contains(side);
        IEnergyTile main = node();
        return main instanceof IEnergySource && (side == null || IC2Sinks.emits(part(main), side));
    }

    @Override public long receiveFlux(long amount, boolean simulate) {
        if (amount <= 0 || tile.getWorld().isRemote || !canReceive() || !(node() instanceof IEnergySink sink)) return 0;
        long accepted = IC2Sinks.inject(sink, side, amount, simulate, false);
        if (!simulate && accepted > 0) changed();
        return accepted;
    }

    @Override public long extractFlux(long amount, boolean simulate) {
        if (amount <= 0 || tile.getWorld().isRemote || !canExtract() || !(node() instanceof IEnergySource source)) return 0;
        long taken = Math.min(amount, FluxMath.quantaLong(source.getOfferedEnergy()));
        if (!simulate && taken > 0) {
            source.drawEnergy(FluxMath.hyeu(taken));
            changed();
        }
        return taken;
    }

    private void changed() { tile.getWorld().markChunkDirty(tile.getPos(), tile); }

    @Override public long getStored() {
        if (energy != null) return FluxMath.quantaLong(energy.getEnergy());
        if (tile instanceof ic2.api.tile.IEnergyStorage storage) return FluxMath.quantaLong(storage.getStored());
        return !tile.getWorld().isRemote && node() instanceof IEnergySource source ? FluxMath.quantaLong(source.getOfferedEnergy()) : 0;
    }

    @Override public long getCapacity() {
        if (energy != null) return FluxMath.quantaLong(energy.getCapacity());
        if (tile instanceof ic2.api.tile.IEnergyStorage storage) return FluxMath.quantaLong(storage.getCapacity());
        long demand = !tile.getWorld().isRemote && node() instanceof IEnergySink sink ? FluxMath.quantaLong(sink.getDemandedEnergy()) : 0;
        long stored = getStored();
        return demand > Long.MAX_VALUE - stored ? Long.MAX_VALUE : stored + demand;
    }

    @Override public int getInputTier() { return node() instanceof IEnergySink sink ? sink.getSinkTier() : FluxTier.ANY; }
    @Override public int getOutputTier() { return node() instanceof IEnergySource source ? source.getSourceTier() : FluxTier.ANY; }
    @Override public long getOutputAmperage() { return node() instanceof IEnergySource source ? Math.max(0, IC2Sinks.packets(source)) : 0; }

    /** The same blast the grid makes, under the same IC2 setting. */
    @Override public void onOvervoltage(int tier) {
        World world = tile.getWorld();
        if (world.isRemote || !MainConfig.get().get("misc/enableEnetExplosions").getBool()) return;
        BlockPos pos = tile.getPos();
        world.setBlockToAir(pos);
        new ExplosionIC2(world, null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 2.5F, 0.75F,
                ExplosionIC2.Type.Electrical).doExplosion();
    }
}

package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.compat.ic2.IC2Port;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.tile.IEnergyConductor;
import ic2.api.energy.tile.IEnergyEmitter;
import ic2.api.energy.tile.IEnergySource;
import ic2.api.energy.tile.IEnergyTile;
import ic2.core.energy.grid.EnergyNetLocal;
import ic2.core.energy.grid.Tile;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;

import java.util.ArrayList;

/**
 * Lets IC2 sources power blocks that are not part of IC2's grid.
 *
 * <p>Runs on the server thread right before the grid starts its own transfer, because the transfer itself
 * may happen on worker threads (IC2's pool, StellarCore's parallel calculator) where the world must not be
 * touched. {@link SourceBudget} keeps a source within its tier and packet count across both.</p>
 */
public final class IC2Output {
    private IC2Output() {}

    /** Called by the patched {@code EnergyNetLocal}. */
    public static void push(EnergyNetLocal net) {
        World world = net.getWorld();
        if (world == null || world.isRemote || net.getSources().isEmpty()) return;
        for (Tile tile : new ArrayList<>(net.getSources())) {
            SourceBudget budget = ((SourceBudget.Holder) tile).uf$budget();
            double owed = budget.settle(tile.getAmount());
            if (tile.isDisabled() || !(tile.getMainTile() instanceof IEnergySource source)) continue;
            int tier = source.getSourceTier();
            int packets = IC2Sinks.packets(source);
            if (tier < 0 || packets <= 0) continue;
            if (owed > 0) push(world, tile, source, Math.min(owed, source.getOfferedEnergy()), tier, packets);
            double limit = Math.min(source.getOfferedEnergy(), EnergyNet.instance.getPowerFromTier(tier) * packets);
            if (!(limit > 0) || budget.gridFirst(limit)) continue;
            double left = push(world, tile, source, limit, tier, packets);
            if (left < limit) budget.leave(left);
        }
    }

    /** @return the part of {@code amount} that nobody took */
    private static double push(World world, Tile tile, IEnergySource source, double amount, int tier, int packets) {
        for (IEnergyTile part : tile.getSubTiles()) {
            if (!(amount > 0)) return 0;
            amount = push(world, source, part, amount, tier, packets);
        }
        return Math.max(0, amount);
    }

    private static double push(World world, IEnergySource source, IEnergyTile part, double left, int tier, int packets) {
        BlockPos pos = EnergyNet.instance.getPos(part);
        if (!world.isBlockLoaded(pos)) return left;
        TileEntity self = world.getTileEntity(pos);
        IEnergyTile emitter = part instanceof IEnergyEmitter ? part : source;
        for (EnumFacing out : EnumFacing.VALUES) {
            BlockPos next = pos.offset(out);
            if (!world.isBlockLoaded(next)) continue;
            TileEntity target = world.getTileEntity(next);
            if (target == null || target.isInvalid()) continue;
            long offer = FluxMath.quantaLong(left);
            long accepted;
            if (target instanceof IEnergyConductor cable) {
                if (!((IEnergyEmitter) emitter).emitsEnergyTo(cable, out)
                        || !cable.acceptsEnergyFrom((IEnergyEmitter) emitter, out.getOpposite())) continue;
                accepted = CableNetwork.routeOut(target, pos, offer, tier, packets);
            } else {
                // Grid members are served by the grid, and blocks with FE of their own push it themselves.
                if (EnergyNet.instance.getSubTile(world, next) != null || !IC2Sinks.emits(emitter, out) || hasOwnFe(self, out)) continue;
                accepted = Delivery.send(target, out.getOpposite(), offer, tier, packets, false, false, false);
                if (accepted > 0) world.markChunkDirty(next, target);
            }
            if (accepted <= 0) continue;
            double drawn = Math.min(left, FluxMath.hyeu(accepted));
            source.drawEnergy(drawn);
            if (self != null) world.markChunkDirty(pos, self);
            left -= drawn;
            if (!(left > 0)) return 0;
        }
        return left;
    }

    private static boolean hasOwnFe(TileEntity tile, EnumFacing side) {
        if (tile == null) return false;
        IEnergyStorage fe = tile.getCapability(CapabilityEnergy.ENERGY, side);
        return fe != null && !(fe instanceof IC2Port);
    }
}

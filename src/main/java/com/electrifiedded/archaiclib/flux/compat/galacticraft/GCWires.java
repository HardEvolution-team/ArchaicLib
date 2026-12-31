package com.electrifiedded.archaiclib.flux.compat.galacticraft;

import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.api.IFluxStorage;
import com.electrifiedded.archaiclib.flux.compat.mekanism.MekPort;
import com.electrifiedded.archaiclib.flux.core.FluxLookup;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.tile.IEnergyConductor;
import micdoodle8.mods.galacticraft.api.transmission.NetworkType;
import micdoodle8.mods.galacticraft.api.transmission.tile.IConductor;
import micdoodle8.mods.galacticraft.api.transmission.tile.IConnector;
import micdoodle8.mods.galacticraft.core.energy.EnergyUtil;
import micdoodle8.mods.galacticraft.core.util.CompatibilityManager;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fml.common.Loader;

import java.util.List;

/** Called from patched Galacticraft code. Its wires shut out the cables of every other mod; here they are let in. */
public final class GCWires {
    private GCWires() {}

    private static final boolean IC2 = Loader.isModLoaded("ic2");

    /** Stands in for {@code Class.isInstance} where a wire asks whether its neighbour is a foreign cable. */
    public static boolean notForeign(Class<?> cable, Object tile) { return false; }

    /** A wire returned what it took where BuildCraft expects what is left. */
    public static long leftover(long accepted, long offered) { return Math.max(0, offered - accepted); }

    /**
     * IC2 passes the packet's direction of travel; a wire took it for the side of the sender. It then crossed its
     * own consumer off the list as "the source", and the packet was lost.
     */
    public static EnumFacing sender(EnumFacing travel) { return travel.getOpposite(); }

    /** Tells a wire which neighbour is sending over FE. */
    public static Object face(Object found, TileEntity wire, Capability<?> capability, EnumFacing side) {
        return capability == CapabilityEnergy.ENERGY && side != null && found == wire && wire.getWorld() != null
                ? new GuardedStorage((IEnergyStorage) found, wire.getWorld(), wire.getPos().offset(side), wire.getPos()) : found;
    }

    /** Fills in the neighbours Galacticraft skipped. Used for the wire's shape, so it also runs on the client. */
    public static TileEntity[] connections(TileEntity[] found, TileEntity wire) {
        if (!(wire instanceof IConductor conductor)) return found;
        for (EnumFacing out : EnumFacing.VALUES) {
            if (found[out.ordinal()] != null || !conductor.canConnect(out, NetworkType.POWER)) continue;
            TileEntity tile = neighbour(wire, out);
            if (tile != null && !(tile instanceof IConnector) && FluxLookup.connects(tile, out.getOpposite())) found[out.ordinal()] = tile;
        }
        return found;
    }

    /** Adds the cables of other mods to the consumers of a wire. */
    public static void addCables(TileEntity wire, List<Object> acceptors, List<EnumFacing> directions) {
        for (EnumFacing out : EnumFacing.VALUES) {
            TileEntity tile = neighbour(wire, out);
            if (tile == null || !isForeignCable(tile)) continue;
            EnumFacing side = out.getOpposite();
            IFluxStorage port = FluxLookup.get(tile, side);
            if (port == null || !port.canReceive()) continue;
            // Galacticraft speaks to Mekanism directly and to everything else over FE.
            if (!(port instanceof IEnergyStorage) && !isMekanism(port)) continue;
            acceptors.add(port instanceof IEnergyStorage fe ? new GuardedStorage(fe, wire.getWorld(), wire.getPos(), tile.getPos()) : tile);
            directions.add(side);
        }
    }

    /** With Mekanism installed, Galacticraft's generators and batteries ignored every other mod next to them. */
    public static float transfer(float sent, TileEntity tile, EnumFacing side, float amount, boolean simulate) {
        if (sent > 0 || !(amount > 0) || tile.getWorld() == null || IC2 && inGrid(tile)) return sent;
        IFluxStorage port = FluxLookup.get(tile, side);
        return port == null || !port.canReceive() ? sent : (float) FluxMath.hyeu(port.receiveFlux(FluxMath.quantaLong(amount), simulate));
    }

    private static TileEntity neighbour(TileEntity wire, EnumFacing out) {
        BlockPos pos = wire.getPos().offset(out);
        TileEntity tile = wire.getWorld().isBlockLoaded(pos) ? wire.getWorld().getTileEntity(pos) : null;
        return tile == null || tile.isInvalid() ? null : tile;
    }

    private static boolean isForeignCable(TileEntity tile) {
        return IC2 && tile instanceof IEnergyConductor || is(CompatibilityManager.classBCTransportPipeTile, tile)
                || is(EnergyUtil.clazzMekCable, tile) || is(EnergyUtil.clazzEnderIOCable, tile);
    }

    private static boolean is(Class<?> type, TileEntity tile) { return type != null && type.isInstance(tile); }

    private static boolean isMekanism(IFluxStorage port) { return port instanceof MekPort; }

    // Galacticraft's sources are grid members themselves, so the grid already serves the others.
    private static boolean inGrid(TileEntity tile) { return EnergyNet.instance.getSubTile(tile.getWorld(), tile.getPos()) != null; }
}

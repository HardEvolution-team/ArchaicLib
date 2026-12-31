package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.api.FluxMode;
import com.electrifiedded.archaiclib.flux.api.FluxTier;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.event.EnergyTileEvent;
import ic2.api.energy.event.EnergyTileLoadEvent;
import ic2.api.energy.event.EnergyTileUnloadEvent;
import ic2.api.energy.tile.IEnergyAcceptor;
import ic2.api.energy.tile.IEnergyConductor;
import ic2.api.energy.tile.IEnergySink;
import ic2.api.energy.tile.IEnergyTile;
import ic2.core.block.TileEntityBlock;
import ic2.core.block.wiring.TileEntityCable;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Carries energy between IC2 cables, from IC2 or any addon, and blocks that are not part of IC2's grid. Paths
 * from an IC2 source to an IC2 sink stay with IC2's EnergyNet; only packets that enter or leave the grid are
 * routed here.
 */
public final class CableNetwork {
    private CableNetwork() {}

    /** Runs a packet is passing through right now. It may cross several, but never the same one twice. */
    private static final ThreadLocal<ArrayDeque<Run>> ROUTING = ThreadLocal.withInitial(ArrayDeque::new);
    private static final int MAX_DEPTH = 16;

    /** Not every change is announced: some blocks only offer their energy side a tick after they were placed. */
    private static final int RUN_LIFETIME = 40;

    /** A block touched by the cable run, and the most one packet may carry on the way there. */
    private record Endpoint(BlockPos cable, BlockPos pos, EnumFacing side, long limit) {}

    private record Step(TileEntity cable, long limit) {}

    /** Everything reachable from one cable. */
    private record Run(World world, Set<BlockPos> cables, List<Endpoint> ends, long walked) {}

    /** Kept until a cable is added, removed or changes its connections, or the run grows old. */
    private static final Map<World, Map<BlockPos, Run>> RUNS = Collections.synchronizedMap(new WeakHashMap<>());

    /** Registered on the event bus when IC2 is present. */
    public static final class Events {
        @SubscribeEvent public void load(EnergyTileLoadEvent e) { changed(e); }

        @SubscribeEvent public void unload(EnergyTileUnloadEvent e) { changed(e); }

        @SubscribeEvent public void unload(WorldEvent.Unload e) { RUNS.remove(e.getWorld()); }

        private static void changed(EnergyTileEvent e) {
            if (e.tile instanceof IEnergyConductor) RUNS.remove(e.getWorld());
        }
    }

    /** Called by the patched {@code updateConnectivity} before IC2 compares and syncs the mask. */
    public static int connections(TileEntityCable cable, int nativeMask) {
        World world = cable.getWorld();
        int mask = nativeMask;
        for (EnumFacing out : EnumFacing.VALUES) {
            int bit = 1 << out.getIndex();
            if ((mask & bit) != 0) continue;
            BlockPos pos = cable.getPos().offset(out);
            if (!world.isBlockLoaded(pos)) continue;
            TileEntity target = world.getTileEntity(pos);
            if (target == null || target.isInvalid() || target instanceof TileEntityBlock || target instanceof IEnergyConductor) continue;
            if (FluxLookup.connects(target, out.getOpposite())) mask |= bit;
        }
        if (mask != ((FluxCable) cable).uf$connections()) RUNS.remove(world);
        return mask;
    }

    /** Called by patched addon cable blocks, on both sides: is there anything here the cable can trade with? */
    public static boolean shows(boolean connected, IBlockAccess world, BlockPos pos, EnumFacing out) {
        if (connected) return true;
        TileEntity target = world.getTileEntity(pos.offset(out));
        return target != null && !target.isInvalid() && target.getWorld() != null && FluxLookup.connects(target, out.getOpposite());
    }

    /** Whether this conductor has joined the grid. */
    public static boolean live(TileEntity cable) {
        World world = cable.getWorld();
        if (world == null || cable.isInvalid()) return false;
        return cable instanceof TileEntityCable own ? own.addedToEnergyNet
                : cable instanceof IEnergyConductor && EnergyNet.instance.getSubTile(world, cable.getPos()) == cable;
    }

    private static Run run(World world, TileEntity start) {
        long now = world.getTotalWorldTime();
        Map<BlockPos, Run> runs = RUNS.get(world);
        Run known = runs == null ? null : runs.get(start.getPos());
        if (known != null && now >= known.walked && now - known.walked < RUN_LIFETIME) return known;
        known = walk(world, start, now);
        // Walking may refresh a cable and drop the old map, so look it up again.
        RUNS.computeIfAbsent(world, w -> new ConcurrentHashMap<>()).put(start.getPos(), known);
        return known;
    }

    private static Run walk(World world, TileEntity start, long now) {
        List<Endpoint> found = new ArrayList<>();
        ArrayDeque<Step> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        visited.add(start.getPos());
        queue.add(new Step(start, limit(start)));
        while (!queue.isEmpty()) {
            Step step = queue.removeFirst();
            IEnergyConductor cable = (IEnergyConductor) step.cable;
            if (cable instanceof FluxCable own) own.uf$refresh();
            for (EnumFacing out : EnumFacing.VALUES) {
                BlockPos next = step.cable.getPos().offset(out);
                if (visited.contains(next) || !world.isBlockLoaded(next)) continue;
                EnumFacing side = out.getOpposite();
                TileEntity tile = world.getTileEntity(next);
                if (tile == null || tile.isInvalid()) continue;
                if (tile instanceof IEnergyConductor neighbor) {
                    if (!live(tile) || !joined(cable, neighbor, out)) continue;
                    visited.add(next);
                    queue.addLast(new Step(tile, Math.min(step.limit, limit(tile))));
                } else if (EnergyNet.instance.getSubTile(world, next) != null
                        || !(tile instanceof TileEntityBlock) && FluxLookup.connects(tile, side)) {
                    found.add(new Endpoint(step.cable.getPos(), next, side, step.limit));
                }
            }
        }
        return new Run(world, visited, found, now);
    }

    /** Painted cables of different colours do not touch. */
    private static boolean joined(IEnergyConductor a, IEnergyConductor b, EnumFacing out) {
        return a.emitsEnergyTo(b, out) && b.acceptsEnergyFrom(a, out.getOpposite());
    }

    /** Without tiers a cable has no rating. With them a packet is held to what the wire survives. */
    private static long limit(TileEntity cable) {
        return FluxMode.current().tiered() ? FluxMath.quantaLong(((IEnergyConductor) cable).getConductorBreakdownEnergy()) : Long.MAX_VALUE;
    }

    /** Energy entering the run from a non-IC2 block. {@code source} is that block, if known. */
    public static long route(TileEntity start, BlockPos source, long amount, boolean simulate, boolean whole) {
        return route(start, source, amount, FluxTier.ANY, 1, simulate, whole, false);
    }

    /** Energy an IC2 source sends towards the non-IC2 blocks of the run. */
    static long routeOut(TileEntity start, BlockPos source, long amount, int tier, long packets) {
        return route(start, source, amount, tier, packets, false, false, true);
    }

    private static long route(TileEntity start, BlockPos source, long amount, int tier, long packets,
                              boolean simulate, boolean whole, boolean fromGrid) {
        World world = start.getWorld();
        if (world == null || world.isRemote || amount <= 0 || !live(start)) return 0;
        ArrayDeque<Run> active = ROUTING.get();
        if (active.size() >= MAX_DEPTH) return 0;
        for (Run r : active) if (r.world == world && r.cables.contains(start.getPos())) return 0;
        Run run = run(world, start);
        int n = run.ends.size();
        if (n == 0) return 0;
        Backflow backflow = Backflow.of(world);
        long now = world.getTotalWorldTime();
        active.push(run);
        try {
            // Start with another block each tick, or the nearest one would starve the rest.
            int first = (int) Math.floorMod(world.getTotalWorldTime(), (long) n);
            Set<BlockPos> served = null;
            long sent = 0;
            for (int i = 0; i < n && sent < amount; i++) {
                Endpoint end = run.ends.get((first + i) % n);
                if (end.pos.equals(source) || served != null && served.contains(end.pos) || !world.isBlockLoaded(end.pos)) continue;
                TileEntity tile = world.getTileEntity(end.pos);
                if (tile == null || tile.isInvalid()) continue;
                long available = Math.min(amount - sent, end.limit);
                if (source != null) available -= backflow.recent(end.pos, source, now);
                if (available <= 0) continue;
                IEnergyTile node = EnergyNet.instance.getSubTile(world, end.pos);
                long accepted;
                if (node != null && gridServes(world, node, end)) {
                    if (fromGrid) continue;
                    accepted = IC2Sinks.inject(sink(world, node, end.pos), end.side, available, simulate, whole);
                } else {
                    // Also grid members that refuse cables, such as Galacticraft's wires.
                    if (tile instanceof TileEntityBlock) continue;
                    accepted = Delivery.send(tile, end.side, available, tier, packets, simulate, whole, source == null);
                }
                if (accepted <= 0) continue;
                if (!simulate) {
                    world.markChunkDirty(end.pos, tile);
                    if (source != null) backflow.sent(source, end.pos, accepted, now);
                }
                if (served == null) served = new HashSet<>();
                served.add(end.pos);
                sent += accepted;
            }
            return sent;
        } finally {
            active.pop();
            if (active.isEmpty()) ROUTING.remove();
        }
    }

    /** Does IC2's own grid link this block to the cable at the end of the run? */
    private static boolean gridServes(World world, IEnergyTile node, Endpoint end) {
        return sink(world, node, end.pos) != null && world.getTileEntity(end.cable) instanceof IEnergyConductor last
                && (node instanceof IEnergyAcceptor part ? part : sink(world, node, end.pos)).acceptsEnergyFrom(last, end.side);
    }

    /** Parts of a multiblock may be plain acceptors; the energy then goes to the main tile. */
    private static IEnergySink sink(World world, IEnergyTile node, BlockPos pos) {
        if (node instanceof IEnergySink sink) return sink;
        return EnergyNet.instance.getTile(world, pos) instanceof IEnergySink main ? main : null;
    }
}

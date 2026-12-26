package com.electrifiedded.archaiclib.haev.api.transport;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-side owner of every transport {@link Network} of one kind (items or fluids). Pipes
 * ({@link TilePipeBase}) register here on load and unregister on invalidate; the manager groups
 * them into connected grids and drives transfer for the whole grid centrally — pipes themselves
 * never tick (checklist #1, #3).
 *
 * <p>Design choices from the checklist:
 * <ul>
 *   <li><b>#7</b> nodes are held in a {@link Long2ObjectOpenHashMap} keyed by {@link
 *       BlockPos#toLong()} — no {@code BlockPos} boxing, less GC.</li>
 *   <li><b>#8</b> only pipe positions live in the graph; the whole component structure is
 *       recomputed lazily on the next tick after any change, never serialized.</li>
 *   <li>connectivity is a coalesced per-dimension BFS rebuild: a burst of placements costs one
 *       rebuild, not one per block (mirrors the energy net and the multiblock framework).</li>
 *   <li><b>#6, #11</b> endpoint <em>faces</em> (where a pipe touches a non-pipe) are found once per
 *       rebuild; the capability behind each face is resolved fresh at transfer time (cheap, and it
 *       means machines placed later are picked up with no rebuild, and receiver re-validation
 *       #19 is automatic).</li>
 *   <li><b>#9, #15, #18</b> each network acts only on ticks where {@code tick % INTERVAL ==
 *       phase}. One mechanism gives staggering (grids spread across the window), the slow-pipe base
 *       rate (a grid moves at most once per {@code INTERVAL} ticks), and a cheap sleep+poll (an
 *       idle grid's action resolves its sources and, finding them empty, does nothing).</li>
 *   <li><b>#10</b> both endpoints are checked for {@link World#isBlockLoaded} before any transfer;
 *       an unloaded chunk is skipped, never errors.</li>
 * </ul>
 *
 * @param <H> the capability handler this manager transfers (item or fluid handler)
 */
public abstract class AbstractTransportManager<H> {

    /** Base period: a grid acts once per this many ticks; also the staggering window. */
    protected static final int INTERVAL = 8;

    /** A registered pipe: the tile (for position/world) plus its connectable facet. */
    private record PipeNode(TileEntity tile, IPipeConnectable pipe) {}

    /** A face where a pipe touches a non-pipe neighbour — a candidate machine endpoint. */
    protected record EndpointFace(BlockPos neighbourPos, EnumFacing accessFace) {}

    /** One connected grid of pipes plus the endpoint faces around it. */
    protected final class Network {
        final World world;
        final List<EndpointFace> endpoints = new ArrayList<>();
        final int phase;            // staggering / slow-pipe offset within INTERVAL
        int roundRobin;             // rotates the sink order for fairness (checklist #14)

        Network(World world, int phase) {
            this.world = world;
            this.phase = phase;
        }
    }

    // Per-dimension state.
    private final Map<Integer, Long2ObjectOpenHashMap<PipeNode>> nodesByDim = new HashMap<>();
    private final Map<Integer, List<Network>> networksByDim = new HashMap<>();
    private final Map<Integer, Boolean> dirtyByDim = new HashMap<>();
    private int tickCounter;
    private int netPhaseSeed; // spreads freshly-built grids across the interval window

    // ------------------------------------------------------------------
    // Subclass hooks
    // ------------------------------------------------------------------

    /** The capability this manager transfers (item handler / fluid handler). */
    protected abstract Capability<H> capability();

    /** True if the handler currently holds something worth extracting (for the sleep poll). */
    protected abstract boolean hasContent(@Nonnull H handler);

    /** True if the handler can supply payload (is a source). */
    protected abstract boolean canExtract(@Nonnull H handler);

    /** True if the handler can accept payload (is a sink). */
    protected abstract boolean canInsert(@Nonnull H handler);

    /**
     * Move payload for one grid action: from the sources into the sinks, simulate-first and
     * conserving. {@code sources}/{@code sinks} are already loaded and non-empty; {@code roundRobin}
     * is a rotating offset the implementation should apply to the sink order for fairness.
     */
    protected abstract void moveOnce(@Nonnull List<Endpoint<H>> sources,
                                     @Nonnull List<Endpoint<H>> sinks, int roundRobin);

    /** A resolved endpoint: its neighbour position (for self-exclusion) and live handler. */
    protected record Endpoint<H>(BlockPos pos, H handler) {}

    // ------------------------------------------------------------------
    // Registration (called from pipe tiles, server thread)
    // ------------------------------------------------------------------

    public void register(@Nonnull TilePipeBase pipe) {
        World world = pipe.getWorld();
        if (world == null || world.isRemote) return;
        int dim = world.provider.getDimension();
        nodesByDim.computeIfAbsent(dim, d -> new Long2ObjectOpenHashMap<>())
                .put(pipe.getPos().toLong(), new PipeNode(pipe, pipe));
        dirtyByDim.put(dim, Boolean.TRUE);
    }

    public void unregister(@Nonnull TilePipeBase pipe) {
        World world = pipe.getWorld();
        if (world == null || world.isRemote) return;
        int dim = world.provider.getDimension();
        Long2ObjectOpenHashMap<PipeNode> nodes = nodesByDim.get(dim);
        if (nodes != null && nodes.remove(pipe.getPos().toLong()) != null) {
            dirtyByDim.put(dim, Boolean.TRUE);
        }
    }

    // ------------------------------------------------------------------
    // Tick + lifecycle events
    // ------------------------------------------------------------------

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tickCounter++;

        // Coalesced rebuild of any dirty dimensions.
        for (Map.Entry<Integer, Boolean> e : dirtyByDim.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue())) rebuild(e.getKey());
        }
        dirtyByDim.clear();

        for (List<Network> networks : networksByDim.values()) {
            for (Network network : networks) {
                if ((tickCounter % INTERVAL) == network.phase) tick(network);
            }
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        World world = event.getWorld();
        if (world.isRemote) return;
        int dim = world.provider.getDimension();
        nodesByDim.remove(dim);
        networksByDim.remove(dim);
        dirtyByDim.remove(dim);
    }

    // ------------------------------------------------------------------
    // Per-network action
    // ------------------------------------------------------------------

    private void tick(Network net) {
        if (net.endpoints.isEmpty()) return;

        List<Endpoint<H>> sources = new ArrayList<>();
        List<Endpoint<H>> sinks = new ArrayList<>();
        Capability<H> cap = capability();

        for (EndpointFace face : net.endpoints) {
            // #10: never touch an unloaded chunk.
            if (!net.world.isBlockLoaded(face.neighbourPos())) continue;
            TileEntity te = net.world.getTileEntity(face.neighbourPos());
            if (te == null || !te.hasCapability(cap, face.accessFace())) continue;
            H handler = te.getCapability(cap, face.accessFace());
            if (handler == null) continue;
            if (canExtract(handler) && hasContent(handler)) sources.add(new Endpoint<>(face.neighbourPos(), handler));
            if (canInsert(handler)) sinks.add(new Endpoint<>(face.neighbourPos(), handler));
        }

        // Sleep: nothing to move (or nowhere to put it) — this action was just a cheap poll.
        if (sources.isEmpty() || sinks.isEmpty()) return;

        net.roundRobin++;
        moveOnce(sources, sinks, net.roundRobin);
    }

    // ------------------------------------------------------------------
    // Component discovery (BFS over adjacent, mutually-connecting pipes)
    // ------------------------------------------------------------------

    private void rebuild(int dim) {
        Long2ObjectOpenHashMap<PipeNode> nodes = nodesByDim.get(dim);
        List<Network> networks = new ArrayList<>();
        if (nodes == null || nodes.isEmpty()) {
            networksByDim.put(dim, networks);
            return;
        }

        java.util.Set<Long> visited = new java.util.HashSet<>();
        for (long start : nodes.keySet().toLongArray()) {
            if (visited.contains(start)) continue;

            World world = nodes.get(start).tile().getWorld();
            Network network = new Network(world, (netPhaseSeed++) % INTERVAL);

            Deque<Long> queue = new ArrayDeque<>();
            queue.add(start);
            visited.add(start);

            while (!queue.isEmpty()) {
                long key = queue.poll();
                PipeNode node = nodes.get(key);
                if (node == null) continue;
                BlockPos pos = BlockPos.fromLong(key);

                for (EnumFacing side : EnumFacing.VALUES) {
                    if (!node.pipe().connects(side)) continue;
                    BlockPos neighbourPos = pos.offset(side);
                    long nKey = neighbourPos.toLong();
                    PipeNode neighbour = nodes.get(nKey);

                    if (neighbour != null && neighbour.pipe().connects(side.getOpposite())) {
                        // Another pipe on the grid — extend the component.
                        if (visited.add(nKey)) queue.add(nKey);
                    } else if (neighbour == null) {
                        // A non-pipe neighbour — a candidate machine endpoint on this face.
                        network.endpoints.add(new EndpointFace(neighbourPos, side.getOpposite()));
                    }
                }
            }
            networks.add(network);
        }
        networksByDim.put(dim, networks);
    }

    // ------------------------------------------------------------------
    // Diagnostics (tests)
    // ------------------------------------------------------------------

    /** Number of independent grids currently tracked in a dimension. */
    public int networkCount(int dim) {
        List<Network> n = networksByDim.get(dim);
        return n == null ? 0 : n.size();
    }

    /** Force any pending rebuilds now (test hook; the tick loop does this automatically in-game). */
    protected void rebuildDirtyNow() {
        for (Map.Entry<Integer, Boolean> e : dirtyByDim.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue())) rebuild(e.getKey());
        }
        dirtyByDim.clear();
    }

    @Nullable
    protected List<Network> networksOf(int dim) {
        return networksByDim.get(dim);
    }
}

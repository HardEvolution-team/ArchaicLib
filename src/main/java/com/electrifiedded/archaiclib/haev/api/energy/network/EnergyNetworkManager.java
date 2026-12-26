package com.electrifiedded.archaiclib.haev.api.energy.network;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nonnull;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The server-side owner of every HellYeah {@link EnergyNetwork}. Tiles that carry an
 * {@link IEnergyConnectable} register themselves here on load and unregister on invalidate; the
 * manager groups them into connected components (grids) and runs {@link EnergyNetwork#distribute()}
 * on each once per server tick.
 *
 * <p>Connectivity is rediscovered lazily: any register/unregister marks the owning dimension
 * dirty, and the components are rebuilt (a cheap BFS over adjacent registered nodes) at the start
 * of the next tick — so a burst of block placements costs one rebuild, not one per block. This
 * mirrors the multiblock framework's "coalesce, then do one deferred pass" approach.
 *
 * <p>Register the instance on the Forge event bus once during mod init:
 * {@code MinecraftForge.EVENT_BUS.register(EnergyNetworkManager.INSTANCE);}
 */
public final class EnergyNetworkManager {

    public static final EnergyNetworkManager INSTANCE = new EnergyNetworkManager();

    private EnergyNetworkManager() {}

    /** A registered node: the tile (for position/world) plus its connectable facet. */
    private record Node(TileEntity tile, IEnergyConnectable connectable) {}

    // Per-dimension state.
    private final Map<Integer, Map<BlockPos, Node>> nodesByDim = new HashMap<>();
    private final Map<Integer, List<EnergyNetwork>> networksByDim = new HashMap<>();
    private final Set<Integer> dirtyDims = new HashSet<>();

    // ------------------------------------------------------------------
    // Registration (called from tiles, server thread)
    // ------------------------------------------------------------------

    public <T extends TileEntity & IEnergyConnectable> void register(@Nonnull T tile) {
        register(tile, tile);
    }

    public void register(@Nonnull TileEntity tile, @Nonnull IEnergyConnectable connectable) {
        World world = tile.getWorld();
        if (world == null || world.isRemote) return;
        int dim = world.provider.getDimension();
        nodesByDim.computeIfAbsent(dim, d -> new HashMap<>())
                .put(tile.getPos(), new Node(tile, connectable));
        dirtyDims.add(dim);
    }

    public void unregister(@Nonnull TileEntity tile) {
        World world = tile.getWorld();
        if (world == null || world.isRemote) return;
        int dim = world.provider.getDimension();
        Map<BlockPos, Node> nodes = nodesByDim.get(dim);
        if (nodes != null && nodes.remove(tile.getPos()) != null) {
            dirtyDims.add(dim);
        }
    }

    // ------------------------------------------------------------------
    // Tick + lifecycle events
    // ------------------------------------------------------------------

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        // Rebuild any dirty dimensions' components first (coalesced).
        if (!dirtyDims.isEmpty()) {
            for (int dim : new ArrayList<>(dirtyDims)) {
                rebuild(dim);
            }
            dirtyDims.clear();
        }

        for (List<EnergyNetwork> networks : networksByDim.values()) {
            for (EnergyNetwork network : networks) {
                network.distribute();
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
        dirtyDims.remove(dim);
    }

    // ------------------------------------------------------------------
    // Component discovery (BFS over adjacent, mutually-connecting nodes)
    // ------------------------------------------------------------------

    private void rebuild(int dim) {
        Map<BlockPos, Node> nodes = nodesByDim.get(dim);
        List<EnergyNetwork> networks = new ArrayList<>();
        if (nodes == null || nodes.isEmpty()) {
            networksByDim.put(dim, networks);
            return;
        }

        Set<BlockPos> visited = new HashSet<>();
        for (Map.Entry<BlockPos, Node> entry : nodes.entrySet()) {
            if (visited.contains(entry.getKey())) continue;

            EnergyNetwork network = new EnergyNetwork();
            Deque<BlockPos> queue = new ArrayDeque<>();
            queue.add(entry.getKey());
            visited.add(entry.getKey());

            while (!queue.isEmpty()) {
                BlockPos pos = queue.poll();
                Node node = nodes.get(pos);
                if (node == null) continue;
                network.addNode(node.connectable());

                for (EnumFacing side : EnumFacing.VALUES) {
                    if (!node.connectable().connectsEnergy(side)) continue;
                    BlockPos neighbourPos = pos.offset(side);
                    if (visited.contains(neighbourPos)) continue;
                    Node neighbour = nodes.get(neighbourPos);
                    if (neighbour == null) continue;
                    // Both sides must agree to connect across the shared face.
                    if (!neighbour.connectable().connectsEnergy(side.getOpposite())) continue;
                    visited.add(neighbourPos);
                    queue.add(neighbourPos);
                }
            }
            networks.add(network);
        }
        networksByDim.put(dim, networks);
    }

    /** Test/diagnostic: number of independent grids currently tracked in a dimension. */
    public int networkCount(int dim) {
        List<EnergyNetwork> n = networksByDim.get(dim);
        return n == null ? 0 : n.size();
    }
}

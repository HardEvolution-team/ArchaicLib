package com.electrifiedded.archaiclib.haev.api.ree.network;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.IFieldSensor;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.IronMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.Magnetics;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticCore;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticEffectsSink;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticModel;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticSolution;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.Winding;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.StoreWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.api.ree.wire.SpanStore;
import com.electrifiedded.archaiclib.haev.api.ree.arc.DischargeSink;
import com.electrifiedded.archaiclib.haev.api.ree.arc.Discharges;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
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
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server-side owner of every Realistic Energy Engine grid, and the singleton that ticks them.
 *
 * <ul>
 *   <li>hosts/devices held in a {@link Long2ObjectOpenHashMap} keyed by {@link BlockPos#toLong()}
 *       (no boxing), per dimension; non-tile devices (pixel parts) come from registered
 *       {@link IReeDeviceProvider}s;</li>
 *   <li>connectivity is a <b>coalesced per-dimension rebuild</b>: a burst of placements costs one
 *       rebuild on the next tick, not one per block;</li>
 *   <li>grids are grouped by a BFS over spatially-adjacent hosts (a device whose terminals sit in
 *       several blocks bridges them), then each grid's exact electrical topology is built by
 *       {@link CircuitAssembler};</li>
 *   <li><b>staggered ticking</b> ({@code tick % INTERVAL == phase}) spreads solves across the window;</li>
 *   <li>{@link World#isBlockLoaded} guards every device before it is added to a solve.</li>
 * </ul>
 *
 * <p><b>Real time.</b> Each solve simulates, in the time domain, exactly the real-time window that
 * elapsed since the grid's last solve ({@value #INTERVAL} ticks = 0.2 s), starting from where the
 * previous window ended: capacitor charge, inductor and winding current, battery state and every
 * source's phase are continuous. Devices read true RMS / mean / peak values of that window.
 */
public final class ReeNetworkManager {

    public static final ReeNetworkManager INSTANCE = new ReeNetworkManager();

    private static final org.apache.logging.log4j.Logger LOGGER =
            org.apache.logging.log4j.LogManager.getLogger(ReeNetworkManager.class);

    /** Base period: a grid solves once per this many ticks; also the staggering window. */
    private static final int INTERVAL = 4;

    /** Real seconds one solve represents: the stagger interval at 20 ticks per second. */
    public static final double WINDOW_SECONDS = INTERVAL / 20.0;

    /** A registered host: the tile plus its wire-host facet (devices also implement IReeDevice). */
    private record HostNode(TileEntity tile, IWireHost host) {}

    /** One connected grid: the hosts/devices in it, plus its stagger phase and carried state. */
    private static final class Grid {
        final World world;
        final List<IWireHost> hosts = new ArrayList<>();
        final List<IReeDevice> devices = new ArrayList<>();
        final int phase;
        /** Last solve's unknowns: Newton warm start (also keeps bistable circuits in their state). */
        double[] warmStart;
        /** Winding current carried between solves, keyed by the winding's first terminal cell. */
        final Map<Long, Double> windingAmps = new HashMap<>();
        /** Free-angle spans of this grid. */
        final List<WireSpan> spans = new ArrayList<>();
        /** Discharges (arcs, contacts) carried across solves and rebuilds. */
        Discharges discharges = new Discharges();
        /** Bare conductor points and their surroundings (refreshed periodically — world reads). */
        List<Discharges.Exposed> exposed;
        Map<Long, DischargeSink.Env> exposedEnv;
        int exposedAge;
        final java.util.Random rnd = new java.util.Random();
        /** Copper topology reused between solves while the grid's geometry is unchanged. */
        final CircuitAssembler.TopologyCache topology = new CircuitAssembler.TopologyCache();
        /** Magnetic model and the voxel count it was built from (rebuilt on any rebuild / count change). */
        MagneticModel magnetics;
        int magneticsVoxels = -1;
        /** What the grid was built from: equal in a rebuilt grid means nothing in it changed. */
        long print;
        /** Highest voltage to earth of any bare point in the last solve. */
        double liveVolts;
        /** Coils as magnets, wires as {ax,ay,az,bx,by,bz,amps} at the crest of the window. */
        List<FieldSource> coils = List.of();
        /** Windings of the last solve and their circuit components. */
        List<Winding> windings = List.of();
        List<Integer> windingComps = List.of();
        double[][] currents = new double[0][];
        double frequency;
        /** Sample of the last window with the strongest wire current, -1 if none. */
        int crest = -1;
        /** Server time the last solves took, ms (smoothed). */
        double millis;
        CircuitAssembler.Assembly assembly;
        Circuit.Solution solution;
        Grid(World world, int phase) { this.world = world; this.phase = phase; }
    }

    private final Map<Integer, Long2ObjectOpenHashMap<HostNode>> nodesByDim = new HashMap<>();
    private final Map<Integer, List<Grid>> gridsByDim = new HashMap<>();
    private final Map<Integer, Boolean> dirtyByDim = new HashMap<>();
    /** The server world of each dimension we have seen (device tiles, wire edits, providers). */
    private final Map<Integer, World> worldByDim = new HashMap<>();
    /** Non-tile device sources (pixel parts). */
    private final List<IReeDeviceProvider> providers = new ArrayList<>();
    private int tickCounter;
    private int gridPhaseSeed;

    private MagneticEffectsSink magneticsSink = MagneticEffectsSink.NONE;
    private WireHeatSink wireHeatSink = WireHeatSink.NONE;
    private DischargeSink dischargeSink = DischargeSink.NONE;
    /** Span temperatures by span id (transient: a span cools to ambient within seconds). */
    private final Map<Integer, Double> spanTemps = new HashMap<>();

    public void installDischargeSink(DischargeSink sink) {
        this.dischargeSink = sink == null ? DischargeSink.NONE : sink;
    }

    /** Extra heat (W) delivered into a span this window by arc roots burning on it. */
    private final Map<Integer, Double> spanRootWatts = new HashMap<>();

    /** Temperature (°C) of a span, ambient if never heated. */
    public double spanTemperature(int spanId) { return spanTemps.getOrDefault(spanId, WireThermal.AMBIENT_C); }

    private ReeNetworkManager() {}

    /** Route store edits to a rebuild: any free-wire change flags the manager dirty for that dim. */
    public void installWireRebuildSink() {
        ReeWireManager.INSTANCE.setRebuildSink(this::markDirty);
    }

    public void installMagneticEffectsSink(MagneticEffectsSink sink) {
        this.magneticsSink = sink == null ? MagneticEffectsSink.NONE : sink;
    }

    public void installWireHeatSink(WireHeatSink sink) {
        this.wireHeatSink = sink == null ? WireHeatSink.NONE : sink;
    }

    /** Register a non-tile device source; its devices join grids on every rebuild. */
    public void addDeviceProvider(IReeDeviceProvider provider) {
        if (provider != null && !providers.contains(provider)) providers.add(provider);
    }

    // ------------------------------------------------------------------
    // Registration (from wire/device tiles, server thread)
    // ------------------------------------------------------------------

    public void register(@Nonnull TileEntity tile) {
        if (!(tile instanceof IWireHost host)) return;
        World world = tile.getWorld();
        if (world == null || world.isRemote) return;
        int dim = world.provider.getDimension();
        worldByDim.put(dim, world);
        nodesByDim.computeIfAbsent(dim, d -> new Long2ObjectOpenHashMap<>())
                .put(tile.getPos().toLong(), new HostNode(tile, host));
        dirtyByDim.put(dim, Boolean.TRUE);
    }

    public void unregister(@Nonnull TileEntity tile) {
        World world = tile.getWorld();
        if (world == null || world.isRemote) return;
        int dim = world.provider.getDimension();
        Long2ObjectOpenHashMap<HostNode> nodes = nodesByDim.get(dim);
        if (nodes != null && nodes.remove(tile.getPos().toLong()) != null) {
            dirtyByDim.put(dim, Boolean.TRUE);
        }
    }

    /** Ask for a rebuild without adding/removing a node — e.g. when a host's voxels change. */
    public void markDirty(@Nonnull World world) {
        if (world.isRemote) return;
        int dim = world.provider.getDimension();
        worldByDim.put(dim, world);
        dirtyByDim.put(dim, Boolean.TRUE);
    }

    /**
     * Device-tile wire voxels (sockets) at a block position — the tile-side half of {@code
     * ReeWireManager#voxelsAt}. Installed as the tile-voxel source at mod init so targeting tools
     * see machine sockets even though they live on tiles, not in the free-wire store.
     */
    public Set<WireVoxel> tileVoxelsAt(@Nonnull World world, @Nonnull BlockPos pos) {
        if (world.isRemote) return Set.of();
        Long2ObjectOpenHashMap<HostNode> nodes = nodesByDim.get(world.provider.getDimension());
        if (nodes == null) return Set.of();
        HostNode n = nodes.get(pos.toLong());
        return n == null ? Set.of() : Set.copyOf(n.host().wireVoxels());
    }

    // ------------------------------------------------------------------
    // Tick + lifecycle
    // ------------------------------------------------------------------

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tickCounter++;

        for (Map.Entry<Integer, Boolean> e : dirtyByDim.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue())) {
                try {
                    rebuild(e.getKey());
                } catch (Exception ex) {
                    LOGGER.error("[REE] rebuild of dim {} failed", e.getKey(), ex);
                }
            }
        }
        dirtyByDim.clear();

        for (List<Grid> grids : gridsByDim.values()) {
            for (Grid grid : grids) {
                if ((tickCounter % INTERVAL) != grid.phase) continue;
                try {
                    long t0 = System.nanoTime();
                    solve(grid);
                    grid.millis += 0.2 * ((System.nanoTime() - t0) / 1e6 - grid.millis);
                } catch (Exception ex) {
                    // One broken grid must never stop the others (or the server tick).
                    LOGGER.error("[REE] grid solve failed ({} devices)", grid.devices.size(), ex);
                }
            }
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        World world = event.getWorld();
        if (world.isRemote) return;
        int dim = world.provider.getDimension();
        nodesByDim.remove(dim);
        gridsByDim.remove(dim);
        dirtyByDim.remove(dim);
        worldByDim.remove(dim);
    }

    // ------------------------------------------------------------------
    // Per-grid solve
    // ------------------------------------------------------------------

    private void solve(Grid grid) {
        if (grid.devices.isEmpty()) return; // pure wire, nothing to energize — sleep.

        List<IReeDevice> live = new ArrayList<>();
        for (IReeDevice d : grid.devices) {
            if (grid.world.isBlockLoaded(d.wirePos())) live.add(d);
        }
        if (live.isEmpty()) return;

        // Magnetics: iron cores + coils from geometry. Coil-interior conductor cells leave the copper
        // assembly so each coil is ONE lumped R + L branch between its lead cells.
        MagneticModel mag = magnetics(grid);
        Set<Long> protectedCells = new HashSet<>();
        for (Winding wd : mag.windings()) {
            protectedCells.add(wd.keyA());
            protectedCells.add(wd.keyB());
        }
        // Extra links: free-angle spans (rho(T)L/A), discharges (Ayrton / contact), leakage of bare
        // points into the conductive bodies they touch.
        refreshExposed(grid);
        List<CircuitAssembler.Link> links = new ArrayList<>();
        for (WireSpan sp : grid.spans) {
            links.add(new CircuitAssembler.Link(sp.keyA(), sp.keyB(),
                    Math.max(1e-6, sp.resistance(spanTemperature(sp.id())))));
        }
        int arcBase = links.size();
        List<Discharges.Link> arcLinks = grid.discharges.links();
        for (Discharges.Link l : arcLinks) {
            links.add(new CircuitAssembler.Link(l.keyA(),
                    l.keyB() == Discharges.EARTH ? CircuitAssembler.EARTH : l.keyB(), Math.max(1e-4, l.ohms()), l.gap()));
        }
        int leakBase = links.size();
        List<Discharges.Exposed> leakCells = new ArrayList<>();
        Set<Long> leakedConductors = new HashSet<>();
        for (Discharges.Exposed e : grid.exposed) {
            DischargeSink.Env env = grid.exposedEnv.get(e.id());
            if (env != null && Double.isFinite(env.leakOhms()) && leakedConductors.add(e.conductor())) {
                links.add(new CircuitAssembler.Link(e.conductor(), CircuitAssembler.EARTH, env.leakOhms()));
                leakCells.add(e);
            }
        }
        CircuitAssembler.Assembly a = CircuitAssembler.assemble(grid.hosts, live,
                mag.hasWinding() ? mag.interiorCells() : Collections.emptySet(), protectedCells, links,
                grid.topology);
        Circuit circuit = a.circuit();
        for (Discharges.Exposed e : grid.exposed) {
            Integer node = a.cellToNode().get(e.conductor());
            if (node != null) circuit.observe(node);
        }

        // Windings as coupled R–L branches with LIVE henries (μr falls toward Curie) and their
        // current carried over from the last solve (flux does not reset every tick).
        List<Winding> injected = new ArrayList<>();
        List<Integer> windingComp = new ArrayList<>();
        List<Integer> modelIndex = new ArrayList<>();
        List<Double> windingHenries = new ArrayList<>();
        for (int w = 0; w < mag.windings().size(); w++) {
            Winding wd = mag.windings().get(w);
            Integer nodeA = a.cellToNode().get(wd.keyA());
            Integer nodeB = a.cellToNode().get(wd.keyB());
            if (nodeA == null || nodeB == null || nodeA.intValue() == nodeB.intValue()) continue;
            double henries, settle;
            if (wd.coreId() < 0) {
                henries = wd.shape().airHenries();
                settle = 5e-8;
            } else {
                MagneticCore core = mag.cores().get(wd.coreId());
                double muR = Magnetics.permeabilityAt(magneticsSink.coreTemperature(grid.world, core.canonicalKey()));
                Winding.Shape s = wd.shape();
                henries = Magnetics.inductance(Math.abs(wd.turns()), s != null ? s.areaM2() : core.crossSectionM2(),
                        s != null ? s.pathM() : core.lengthM(), muR);
                settle = 5e-6;
            }
            double i0 = grid.windingAmps.getOrDefault(windingKey(wd), 0.0);
            // Eddy currents in the core (and the coil's own capacitance) let the flux go over a few
            // microseconds, which is what bounds the kick of an interrupted coil.
            circuit.addComponent(new Component.Resistor(nodeA, nodeB, Math.max(henries / settle, 100 * wd.resistanceOhms())));
            windingComp.add(circuit.addComponent(new Component.WindingBranch(nodeA, nodeB,
                    wd.resistanceOhms(), henries, wd.coreId(), i0)));
            circuit.useExplicitCoupling(windingComp.get(windingComp.size() - 1));
            injected.add(wd);
            modelIndex.add(w);
            windingHenries.add(henries);
        }
        for (int i = 0; i < injected.size(); i++) for (int j = i + 1; j < injected.size(); j++) {
            double k = mag.coupling()[modelIndex.get(i)][modelIndex.get(j)];
            if (k == 0 && injected.get(i).coreId() >= 0 && injected.get(i).coreId() == injected.get(j).coreId()) k = 0.9;
            if (k != 0) circuit.couple(windingComp.get(i), windingComp.get(j), k * Math.sqrt(windingHenries.get(i) * windingHenries.get(j)));
        }
        // Ampere-turns: together on one core (a loaded secondary cancels most of its primary), alone in air.
        List<int[]> magnets = new ArrayList<>();
        Map<Integer, List<Integer>> onCore = new java.util.LinkedHashMap<>();
        for (int i = 0; i < injected.size(); i++) {
            onCore.computeIfAbsent(injected.get(i).coreId() >= 0 ? injected.get(i).coreId() : -1 - i, x -> new ArrayList<>()).add(i);
        }
        for (List<Integer> l : onCore.values()) {
            int[] comps = new int[l.size()];
            double[] turns = new double[l.size()];
            for (int q = 0; q < comps.length; q++) {
                int i = l.get(q);
                comps[q] = windingComp.get(i);
                double k = q == 0 ? 1 : mag.coupling()[modelIndex.get(l.get(0))][modelIndex.get(i)];
                turns[q] = Math.abs(injected.get(i).turns()) * (k < 0 ? -1 : 1);
            }
            magnets.add(new int[]{l.get(0), circuit.addCurrentSum(comps, turns)});
        }
        grid.windings = injected;
        grid.windingComps = windingComp;
        circuit.tieIslands(ISLAND_OHMS);

        // Time-domain solve of the real-time window that just elapsed. Absolute time keeps every
        // source's phase continuous between solves.
        double endTime = grid.world.getTotalWorldTime() / 20.0;
        Circuit.Solution solution = circuit.solveTransient(endTime, WINDOW_SECONDS, a.frequency(),
                grid.warmStart);
        if (!solution.isValid()) {
            // Numerical failure (should be rare): fall back to the steady-state solvers so the grid
            // still reports something, and forget the warm start.
            grid.warmStart = null;
            if (a.frequency() > 0) {
                solution = circuit.hasDiodes() ? circuit.solveRectified(a.frequency())
                                               : circuit.solveAC(a.frequency());
            } else {
                solution = circuit.solveDC();
            }
        } else {
            grid.warmStart = solution.finalUnknowns();
            grid.windingAmps.clear();
            for (int k = 0; k < injected.size(); k++) {
                grid.windingAmps.put(windingKey(injected.get(k)), solution.componentFinalState(windingComp.get(k)));
            }
        }

        // The grid's drive (waveform/frequency) for display: the highest-frequency source-like device.
        IReeDevice.Drive drive = IReeDevice.Drive.DC;
        for (IReeDevice d : a.devices()) {
            IReeDevice.Drive dd = d.drive();
            if (dd.isSourceLike() && (drive == IReeDevice.Drive.DC || dd.frequencyHz() > drive.frequencyHz())) {
                drive = dd;
            }
        }

        grid.assembly = a;
        grid.solution = solution;
        grid.frequency = drive.frequencyHz();
        grid.coils = magnetsOf(mag, injected, magnets, solution);
        grid.currents = spanCurrents(grid, a, solution);

        for (int i = 0; i < a.devices().size(); i++) {
            try {
                a.devices().get(i).onSolved(solution, a.deviceTerminalNodes().get(i), drive);
            } catch (Exception ex) {
                LOGGER.error("[REE] device onSolved failed", ex);
            }
        }

        if (mag.hasCore() || !injected.isEmpty()) {
            try {
                applyMagnetics(grid.world, mag, injected, windingComp, magnets, a.devices(), solution,
                        drive.frequencyHz());
            } catch (Exception ex) {
                LOGGER.error("[REE] magnetics post-process failed", ex);
            }
        }

        if (!a.conductorEdges().isEmpty()) {
            try {
                applyWireHeat(grid.world, a, solution);
            } catch (Exception ex) {
                LOGGER.error("[REE] wire-heat post-process failed", ex);
            }
        }

        try {
            applySpansAndDischarges(grid, a, solution, arcBase, arcLinks, leakBase, leakCells);
        } catch (Exception ex) {
            LOGGER.error("[REE] discharge post-process failed", ex);
        }
    }

    /**
     * The grid's magnetic model. Geometry edits rebuild the grid (new Grid object), so the model is
     * only recomputed if a host's voxel count changed under us (a tile editing itself in place).
     */
    private static MagneticModel magnetics(Grid grid) {
        Set<Long> pins = null;

        int count = 0;
        for (IWireHost h : grid.hosts) count += h.wireVoxels().size();
        if (grid.magnetics == null || count != grid.magneticsVoxels) {
            pins = new HashSet<>();
            for (IReeDevice d : grid.devices) for (IReeDevice.Terminal t : d.terminals()) {
                pins.add(CircuitAssembler.cellKey(d.terminalPos(t).toLong(), t.socket().x(), t.socket().y(), t.socket().z()));
            }
            for (WireSpan sp : grid.spans) { pins.add(sp.keyA()); pins.add(sp.keyB()); }
            grid.magnetics = MagneticAssembler.assemble(grid.hosts, pins);
            grid.magneticsVoxels = count;
        }
        return grid.magnetics;
    }

    /** Spacing of the sample points along a bare span, m. */
    private static final double EXPOSED_STEP_M = 1.0 / 32.0;
    private static final int MAX_EXPOSED = 2048;
    /** Earth surroundings are probed at every n-th sample of a span (neighbours share it). */
    private static final int ENV_STRIDE = 4;

    /** Id of the k-th sample point of a span (bit 49 alone: disjoint from cell and free-node keys). */
    private static long spanPointId(int spanId, int k) { return (1L << 49) | ((long) spanId << 8) | (k & 0xFF); }

    /** Span id of a span sample point id, or −1 for a voxel cell. */
    public static int spanOfPoint(long id) {
        return id >= 0 && (id & (0b11L << 48)) == (1L << 49) ? (int) ((id >> 8) & 0xFFFFFFFFFFL) : -1;
    }

    /** Recompute the grid's bare points and their surroundings every ~2 s (or after a rebuild). */
    private void refreshExposed(Grid grid) {
        // Nothing can strike from a wire at a few volts: look around it less often.
        if (grid.exposed != null && grid.exposedAge++ < (grid.liveVolts < 300 ? 30 : 10)) return;
        grid.exposedAge = 0;
        List<Discharges.Exposed> out = new ArrayList<>();
        Map<Long, DischargeSink.Env> env = new HashMap<>();
        // Metal in one piece: arc roots slide along it.
        Map<Long, Long> parent = new HashMap<>();
        java.util.function.LongUnaryOperator find = new java.util.function.LongUnaryOperator() {
            @Override public long applyAsLong(long k) {
                long r = k;
                while (parent.containsKey(r) && parent.get(r) != r) r = parent.get(r);
                if (r != k) parent.put(k, r);
                return r;
            }
        };
        Map<Long, WireVoxel> bareCells = new HashMap<>();
        for (IWireHost h : grid.hosts) {
            long p = h.wirePos().toLong();
            for (WireVoxel v : h.wireVoxels()) if (v.isBare()) bareCells.put(CircuitAssembler.cellKey(p, v.x(), v.y(), v.z()), v);
        }
        for (Map.Entry<Long, WireVoxel> e : bareCells.entrySet()) {
            WireVoxel v = e.getValue();
            BlockPos bp = WireSpan.blockOf(e.getKey());
            for (EnumFacing f : new EnumFacing[]{EnumFacing.UP, EnumFacing.EAST, EnumFacing.SOUTH}) {
                int nx = v.x() + f.getXOffset(), ny = v.y() + f.getYOffset(), nz = v.z() + f.getZOffset();
                BlockPos np = nx > 15 || ny > 15 || nz > 15 ? bp.offset(f) : bp;
                long nk = CircuitAssembler.cellKey(np.toLong(), nx & 15, ny & 15, nz & 15);
                WireVoxel o = bareCells.get(nk);
                if (o == null || !v.connects(f) || !o.connects(f.getOpposite()) || !v.fusesWith(o)) continue;
                long ra = find.applyAsLong(e.getKey()), rb = find.applyAsLong(nk);
                if (ra != rb) parent.put(ra, rb);
            }
        }
        for (WireSpan sp : grid.spans) {
            if (!sp.bare()) continue;
            long ra = find.applyAsLong(sp.keyA()), rb = find.applyAsLong(sp.keyB());
            if (ra != rb) parent.put(ra, rb);
        }
        for (IWireHost h : grid.hosts) {
            long p = h.wirePos().toLong();
            for (WireVoxel v : h.wireVoxels()) {
                if (!v.isBare() || out.size() >= MAX_EXPOSED) continue;
                long key = CircuitAssembler.cellKey(p, v.x(), v.y(), v.z());
                if (!grid.world.isBlockLoaded(WireSpan.blockOf(key))) continue;
                double[] c = WireSpan.centre(key);
                DischargeSink.Env e = dischargeSink.environment(grid.world, c[0], c[1], c[2]);
                env.put(key, e);
                out.add(new Discharges.Exposed(key, key, find.applyAsLong(key), c[0], c[1], c[2], 0, e.earth()));
            }
        }
        for (WireSpan sp : grid.spans) {
            if (!sp.bare()) continue;
            if (!grid.world.isBlockLoaded(sp.midBlock())) continue;
            long body = find.applyAsLong(sp.keyA());
            double len = sp.lengthM();
            int n = Math.max(1, Math.min(250, (int) Math.ceil(len / EXPOSED_STEP_M)));
            DischargeSink.Env shared = null;
            for (int k = 0; k <= n && out.size() < MAX_EXPOSED; k++) {
                double t = k / (double) n;
                double[] c = sp.pointAt(t);
                if (k % ENV_STRIDE == 0 || k == n || shared == null) {
                    shared = dischargeSink.environment(grid.world, c[0], c[1], c[2]);
                }
                long id = spanPointId(sp.id(), k);
                env.put(id, shared);
                out.add(new Discharges.Exposed(id, t < 0.5 ? sp.keyA() : sp.keyB(), body, c[0], c[1], c[2], 0, shared.earth()));
            }
        }
        grid.exposed = out;
        grid.exposedEnv = env;
    }

    private void applySpansAndDischarges(Grid grid, CircuitAssembler.Assembly a, Circuit.Solution solution,
                                         int arcBase, List<Discharges.Link> arcLinks,
                                         int leakBase, List<Discharges.Exposed> leakCells) {
        int[] comp = a.linkComponents();
        boolean ok = solution.isValid();
        Map<Long, Integer> cellToNode = a.cellToNode();

        // --- discharges: arcs, sparks, contacts, corona ---
        Discharges.Result result = null;
        List<DischargeSink.Live> liveCells = List.of();
        if (!grid.exposed.isEmpty() || !grid.discharges.isEmpty()) {
            Map<Integer, double[]> arcAmps = new HashMap<>();
            for (int k = 0; k < arcLinks.size(); k++) {
                int c = comp[arcBase + k];
                Circuit.GapStats gs = ok && c >= 0 ? solution.gapStats(c) : null;
                double[] m;
                if (gs != null) {
                    m = new double[Discharges.M_LEN];
                    m[Discharges.M_RMS] = solution.componentCurrentRms(c);
                    m[Discharges.M_PEAK] = Math.max(gs.peakAmps(), solution.componentCurrentPeak(c));
                    m[Discharges.M_FIRES] = gs.fires();
                    m[Discharges.M_ON] = gs.onFraction();
                    m[Discharges.M_ENERGY] = gs.energyJ();
                    m[Discharges.M_MAX_PULSE] = gs.maxPulseJ();
                    m[Discharges.M_ON_END] = gs.onAtEnd() ? 1 : 0;
                    m[Discharges.M_POLARITY] = polarity(solution.componentVoltageMean(c), solution.componentVoltageRms(c));
                    m[Discharges.M_SECONDS] = gs.seconds();
                } else {
                    m = ok && c >= 0 ? new double[]{solution.componentCurrentRms(c), solution.componentCurrentPeak(c)}
                            : new double[]{0, 0};
                }
                arcAmps.put(arcLinks.get(k).arcId(), m);
            }
            List<Discharges.Exposed> cells = new ArrayList<>(grid.exposed.size());
            for (Discharges.Exposed e : grid.exposed) {
                Integer node = cellToNode.get(e.conductor());
                if (node != null) cells.add(e.withNode(node));
            }
            final Circuit.Solution sol = solution;
            Discharges.Voltages volts = ok
                    ? (x, y) -> { double v = sol.voltagePeak(x, y); return Double.isFinite(v) ? Math.abs(v) : 0; }
                    : (x, y) -> 0;
            Discharges.Air air = Discharges.Air.STANDARD;
            if (!cells.isEmpty()) {
                DischargeSink.Env e0 = grid.exposedEnv.get(cells.get(0).id());
                if (e0 != null) air = e0.air();
            }
            grid.discharges.driveHz = a.frequency();
            // The arc's current at the crest, with its direction, and the field that pushes it: wires
            // carry current in step with the arc, a coil fed separately only counts by its steady part.
            boolean ac = a.frequency() > 0;
            for (Discharges.Arc arc : grid.discharges.arcs()) {
                Integer na = cellToNode.get(arc.keyA), nb = arc.keyB == Discharges.EARTH ? Integer.valueOf(0) : cellToNode.get(arc.keyB);
                double[] m = arcAmps.get(arc.id);
                double v = grid.crest < 0 || na == null || nb == null ? 0 : solution.voltageAt(na, nb, grid.crest);
                arc.flow = m == null ? 0 : Math.signum(v) * m[Discharges.M_RMS] * (ac ? Math.sqrt(2) : 1);
            }
            grid.discharges.field = (x, y, z) -> {
                double[] b = new double[3];
                for (double[] c : grid.currents) biotSavart(c, x, y, z, b);
                if (ac) for (int q = 0; q < 3; q++) b[q] *= 0.5;
                coilField(grid.world, x, y, z, true, b);
                return b;
            };
            result = grid.discharges.step(cells, key -> {
                if (key == Discharges.EARTH) return 0;
                Integer n = cellToNode.get(key);
                return n == null ? -1 : n;
            }, volts, arcAmps, air, dischargeSink.probe(grid.world), WINDOW_SECONDS, grid.rnd);
            // Arc roots heat the spans they burn on.
            for (Discharges.Arc arc : result.arcs()) {
                double w = arc.rootWatts();
                if (w <= 0) continue;
                int sa = spanOfPoint(arc.rootA), sb = spanOfPoint(arc.rootB);
                if (sa >= 0) spanRootWatts.merge(sa, w, Double::sum);
                if (sb >= 0) spanRootWatts.merge(sb, w, Double::sum);
            }
            Map<Long, Double> leakAmps = new HashMap<>();
            for (int k = 0; k < leakCells.size(); k++) {
                int c = comp[leakBase + k];
                leakAmps.put(leakCells.get(k).conductor(), ok && c >= 0 ? solution.componentCurrentRms(c) : 0.0);
            }
            liveCells = new ArrayList<>(cells.size());
            Map<Integer, Double> toEarth = new HashMap<>();
            grid.liveVolts = 0;
            for (Discharges.Exposed e : cells) {
                DischargeSink.Env env = grid.exposedEnv.get(e.id());
                double ve = toEarth.computeIfAbsent(e.node(), q -> volts.peak(q, 0));
                grid.liveVolts = Math.max(grid.liveVolts, ve);
                liveCells.add(new DischargeSink.Live(e, ve,
                        leakAmps.getOrDefault(e.conductor(), 0.0), env != null && env.inWater()));
            }
        }

        // --- spans: I^2 R(T) heating (+ arc roots), insulation, burnout ---
        int ns = grid.spans.size();
        if (ns > 0) {
            List<DischargeSink.SpanState> states = new ArrayList<>(ns);
            List<WireSpan> molten = new ArrayList<>();
            List<Double> moltenAmps = new ArrayList<>();
            for (int i = 0; i < ns; i++) {
                WireSpan sp = grid.spans.get(i);
                double t = spanTemperature(sp.id());
                double cur = ok && comp[i] >= 0 ? solution.componentCurrentRms(comp[i]) : 0;
                double watts = cur * cur * sp.resistance(t) + spanRootWatts.getOrDefault(sp.id(), 0.0);
                double amb = WireThermal.ambientAt(grid.world, sp.midBlock().toLong());
                t = WireThermal.stepWithPower(t, watts, sp.wireMaterial(), WINDOW_SECONDS, Math.max(0.01, sp.lengthM()), amb,
                        sp.wireMaterial().conductorDiameterM());
                if (Math.abs(t - amb) < 0.5) spanTemps.remove(sp.id()); else spanTemps.put(sp.id(), t);
                boolean melt = WireThermal.isMolten(t, sp.wireMaterial());
                states.add(new DischargeSink.SpanState(sp, t, cur, melt));
                if (melt) { molten.add(sp); moltenAmps.add(cur); }
            }
            spanRootWatts.clear();
            dischargeSink.spans(grid.world, states, WINDOW_SECONDS);
            for (int k = 0; k < molten.size(); k++) {
                WireSpan sp = molten.get(k);
                spanTemps.remove(sp.id());
                // A conductor melting through under load draws an arc across the parting ends.
                double amps = moltenAmps.get(k);
                if (amps > 0.5) {
                    grid.discharges.drawArc(sp.keyA(), sp.keyB(), sp.pointAt(0.49), sp.pointAt(0.51), amps);
                }
                ReeWireManager.INSTANCE.removeSpan(grid.world, sp.id());
            }
        }
        if (result != null) dischargeSink.apply(grid.world, result, liveCells, WINDOW_SECONDS);
        if (DEBUG && result == null && (grid.world.getTotalWorldTime() % 20) < INTERVAL) {
            LOGGER.info("[REE] {} ms, {} nodes, grid {} dev, ok {}, no bare metal", String.format("%.2f", grid.millis), a.circuit().nodeCount(), a.devices().size(), ok);
        }
        if (DEBUG && result != null && (grid.world.getTotalWorldTime() % 20) < INTERVAL) {
            double vmax = 0;
            for (DischargeSink.Live l : liveCells) vmax = Math.max(vmax, l.volts());
            StringBuilder sb = new StringBuilder();
            for (Discharges.Arc arc : result.arcs()) {
                sb.append(String.format(" [%s %d L=%.3f I=%.4f f=%.1fHz E=%.3fJ pol=%.2f Hz=%.0f Vb=%.0f e=%b V=%.0f R=%.0f y=%.2f]", arc.kind, arc.id, arc.lengthM, arc.amps, arc.rateHz, arc.pulseJ, arc.polarity, arc.driveHz, arc.breakdownV, arc.toEarth,
                        arc.volts, arc.ohms(), Math.min(arc.path[0][1], arc.path[arc.path.length - 1][1])));
            }
            double imax = 0, tmax = 0;
            for (int i = 0; i < grid.spans.size(); i++) {
                if (ok && comp[i] >= 0) imax = Math.max(imax, solution.componentCurrentRms(comp[i]));
                tmax = Math.max(tmax, spanTemperature(grid.spans.get(i).id()));
            }
            LOGGER.info("[REE] " + String.format("%.2f ms, %d nodes, ", grid.millis, a.circuit().nodeCount()) + "grid {} dev, ok {}, {} exposed, vmax(earth) {} V, spans {} (Imax {} A, Tmax {} C), sparks {}, ended {}{}",
                    grid.devices.size(), ok, grid.exposed.size(), String.format("%.0f", vmax), grid.spans.size(),
                    String.format("%.2f", imax), String.format("%.0f", tmax), result.sparks().size(), result.ended().size(), sb);
        }
    }

    private static final boolean DEBUG = Boolean.getBoolean("haev.reeDebug");

    /** DC-ness of a waveform: mean / RMS (±1 DC, 0 AC). */
    private static double polarity(double mean, double rms) {
        return rms > 1e-9 ? Math.max(-1, Math.min(1, mean / rms)) : 0;
    }

    /**
     * Recover each copper segment's true-RMS current and hand the array to the wire-heat sink.
     * Segments are grouped by reduced edge: one component per group, then expanded to every member
     * pair — so a 3000-voxel line heats segment-by-segment exactly like an unreduced solve would.
     */
    private void applyWireHeat(World world, CircuitAssembler.Assembly a, Circuit.Solution solution) {
        List<CircuitAssembler.ConductorEdge> edges = a.conductorEdges();
        List<CircuitAssembler.EdgeGroup> groups = a.edgeGroups();
        double[] groupCurrents = new double[groups.size()];
        if (solution.isValid()) {
            for (int g = 0; g < groups.size(); g++) {
                groupCurrents[g] = solution.componentCurrentRms(groups.get(g).componentIndex());
            }
        }
        double[] currents = new double[edges.size()];
        for (int i = 0; i < edges.size(); i++) {
            int g = edges.get(i).edge();
            currents[i] = g >= 0 && g < groupCurrents.length ? groupCurrents[g] : 0;
        }
        wireHeatSink.apply(world, edges, currents);
    }

    /**
     * Turn the solved windings into each core's magnetic operating point and hand it to the sink.
     * H follows the winding's PEAK current (B saturates on the crest), losses use the drive
     * frequency — a DC electromagnet holds without heating, an AC/pulsed one heats its core.
     */
    private void applyMagnetics(World world, MagneticModel mag, List<Winding> injected,
                                List<Integer> windingComp, List<int[]> magnets, List<IReeDevice> devices,
                                Circuit.Solution solution, double frequency) {
        int nCores = mag.cores().size();
        double[] fluxB = new double[nCores];
        double[] loss = new double[nCores];
        double[] force = new double[nCores];
        double[] muR = new double[nCores];
        for (int c = 0; c < nCores; c++) {
            double temp = magneticsSink.coreTemperature(world, mag.cores().get(c).canonicalKey());
            muR[c] = Magnetics.permeabilityAt(temp);
        }

        double peakCurrent = 0, peakTurns = 0, peakLength = 0, peakArea = 0;
        if (solution.isValid()) {
            for (int k = 0; k < injected.size(); k++) {
                Winding wd = injected.get(k);
                double current = solution.componentCurrentPeak(windingComp.get(k));
                if (current > peakCurrent) {
                    MagneticCore core = wd.coreId() < 0 ? null : mag.cores().get(wd.coreId());
                    peakCurrent = current;
                    peakTurns = Math.abs(wd.turns());
                    peakLength = core == null ? wd.shape().pathM() : core.lengthM();
                    peakArea = core == null ? wd.shape().areaM2() : core.crossSectionM2();
                }
            }
            for (int[] m : magnets) {
                int c = injected.get(m[0]).coreId();
                if (c < 0) continue;
                fluxB[c] = Magnetics.fluxDensity(Magnetics.fieldIntensity(1, solution.currentSumPeak(m[1]),
                        mag.cores().get(c).lengthM()), muR[c]);
            }
        }

        for (int c = 0; c < nCores; c++) {
            MagneticCore core = mag.cores().get(c);
            loss[c] = Magnetics.coreLoss(frequency, Math.abs(fluxB[c]), core.volumeM3(),
                    core.crossSectionM2(), core.lengthM(), muR[c]);
            force[c] = Magnetics.attractionForce(fluxB[c], core.crossSectionM2());
        }

        double peak = 0;
        for (double b : fluxB) peak = Math.max(peak, Math.abs(b));
        for (int[] m : magnets) {
            Winding w = injected.get(m[0]);
            if (w.coreId() < 0) peak = Math.max(peak, IronMaterial.MU0 * Math.abs(solution.currentSumPeak(m[1])) / w.shape().pathM());
        }
        for (IReeDevice d : devices) {
            if (d instanceof IFieldSensor sensor) {
                sensor.onFieldMeasured(peak, frequency, peakCurrent, peakTurns, peakLength, peakArea);
            }
        }

        if (DEBUG && (world.getTotalWorldTime() % 20) < INTERVAL) {
            LOGGER.info("[REE] " + injected.stream().map(w -> String.format("N=%.1f k=%d", w.turns(), w.coreId())).toList() + " Ipk " + windingComp.stream().map(c -> String.format("%.3fA/%.1fV", solution.componentCurrentPeak(c), solution.componentVoltagePeak(c))).toList() + " magnetics: cores {}, windings {}, f {} Hz, Ipeak {} A, B {} T, loss {} W, T {} C",
                    nCores, injected.size(), frequency, String.format("%.1f", peakCurrent), java.util.Arrays.toString(fluxB),
                    java.util.Arrays.toString(loss), nCores > 0 ? magneticsSink.coreTemperature(world, mag.cores().get(0).canonicalKey()) : 0);
        }
        magneticsSink.apply(world, new MagneticSolution(mag.cores(), fluxB, loss, force, frequency));
    }

    // ------------------------------------------------------------------
    // Component discovery (BFS over spatially-adjacent hosts)
    // ------------------------------------------------------------------

    private void rebuild(int dim) {
        List<Grid> grids = new ArrayList<>();
        Long2ObjectOpenHashMap<HostNode> deviceNodes = nodesByDim.get(dim);

        World world = worldByDim.get(dim);
        if (world == null && deviceNodes != null) {
            for (HostNode n : deviceNodes.values()) {
                if (n.tile().getWorld() != null) { world = n.tile().getWorld(); break; }
            }
        }
        if (world == null) { gridsByDim.put(dim, grids); return; }

        WireStore store = ReeWireManager.INSTANCE.store(world);

        // Union all node positions: device tiles + free-wire cells. Each maps to a host we can add.
        Long2ObjectOpenHashMap<IWireHost> hostByPos = new Long2ObjectOpenHashMap<>();
        Long2ObjectOpenHashMap<List<IReeDevice>> devicesByPos = new Long2ObjectOpenHashMap<>();
        Map<IReeDevice, long[]> spanOf = new IdentityHashMap<>();
        if (deviceNodes != null) {
            for (Long2ObjectOpenHashMap.Entry<HostNode> e : deviceNodes.long2ObjectEntrySet()) {
                hostByPos.put(e.getLongKey(), e.getValue().host());
                if (e.getValue().host() instanceof IReeDevice d) {
                    devicesByPos.computeIfAbsent(e.getLongKey(), k -> new ArrayList<>()).add(d);
                }
            }
        }
        for (long key : store.positions().toLongArray()) {
            if (!hostByPos.containsKey(key)) {
                hostByPos.put(key, new StoreWireHost(BlockPos.fromLong(key), store));
            }
        }
        // Non-tile devices (pixel parts): indexed at EVERY block their terminals sit in, so a part
        // lying across a block seam bridges both blocks into one grid. Their pins are ordinary
        // store conductors, so a host already exists at each of those positions.
        for (IReeDeviceProvider provider : providers) {
            for (IReeDevice d : provider.devices(world)) {
                Set<Long> positions = new HashSet<>();
                positions.add(d.wirePos().toLong());
                for (IReeDevice.Terminal t : d.terminals()) positions.add(d.terminalPos(t).toLong());
                long[] span = positions.stream().mapToLong(Long::longValue).toArray();
                spanOf.put(d, span);
                for (long p : span) {
                    devicesByPos.computeIfAbsent(p, k -> new ArrayList<>()).add(d);
                    if (!hostByPos.containsKey(p)) hostByPos.put(p, new StoreWireHost(BlockPos.fromLong(p), store));
                }
            }
        }
        if (hostByPos.isEmpty()) { gridsByDim.put(dim, grids); return; }

        // Free-angle spans join their ends — blocks, or free nodes in mid-air — into one grid.
        SpanStore spanStore = ReeWireManager.INSTANCE.spans(world);
        Map<Long, List<WireSpan>> spansAtBlock = new HashMap<>();
        Map<Long, List<WireSpan>> spansAtFree = new HashMap<>();
        for (WireSpan sp : spanStore.all()) {
            for (long k : new long[]{sp.keyA(), sp.keyB()}) {
                if (WireSpan.isFree(k)) spansAtFree.computeIfAbsent(k, x -> new ArrayList<>()).add(sp);
                else spansAtBlock.computeIfAbsent(k >> 12, x -> new ArrayList<>()).add(sp);
            }
        }
        // Discharges carry over the rebuild.
        List<Discharges> carried = new ArrayList<>();
        for (Grid old : gridsByDim.getOrDefault(dim, List.of())) if (!old.discharges.isEmpty()) carried.add(old.discharges);

        Set<Long> visited = new HashSet<>();
        Set<Long> visitedFree = new HashSet<>();
        for (long start : hostByPos.keySet().toLongArray()) {
            if (!visited.add(start)) continue;
            Grid grid = new Grid(world, (gridPhaseSeed++) % INTERVAL);
            Set<IReeDevice> inGrid = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<WireSpan> gridSpans = new java.util.LinkedHashSet<>();
            Set<Long> gridKeys = new HashSet<>();
            Deque<Long> queue = new ArrayDeque<>();
            Deque<Long> freeQueue = new ArrayDeque<>();
            queue.add(start);

            while (!queue.isEmpty() || !freeQueue.isEmpty()) {
                List<WireSpan> touching;
                if (!queue.isEmpty()) {
                    long key = queue.poll();
                    IWireHost host = hostByPos.get(key);
                    if (host == null) continue;
                    grid.hosts.add(host);
                    long hp = host.wirePos().toLong();
                    for (WireVoxel v : host.wireVoxels()) gridKeys.add(CircuitAssembler.cellKey(hp, v.x(), v.y(), v.z()));
                    List<IReeDevice> devs = devicesByPos.get(key);
                    if (devs != null) {
                        for (IReeDevice dev : devs) {
                            if (!inGrid.add(dev)) continue;
                            grid.devices.add(dev);
                            long[] span = spanOf.get(dev);
                            if (span != null) {
                                for (long p : span) if (hostByPos.containsKey(p) && visited.add(p)) queue.add(p);
                            }
                        }
                    }
                    BlockPos pos = BlockPos.fromLong(key);
                    for (EnumFacing side : EnumFacing.VALUES) {
                        long nKey = pos.offset(side).toLong();
                        if (hostByPos.containsKey(nKey) && visited.add(nKey)) queue.add(nKey);
                    }
                    touching = spansAtBlock.getOrDefault(key, List.of());
                } else {
                    long fk = freeQueue.poll();
                    gridKeys.add(fk);
                    touching = spansAtFree.getOrDefault(fk, List.of());
                }
                for (WireSpan sp : touching) {
                    if (!gridSpans.add(sp)) continue;
                    for (long k : new long[]{sp.keyA(), sp.keyB()}) {
                        if (WireSpan.isFree(k)) {
                            if (visitedFree.add(k)) freeQueue.add(k);
                        } else {
                            long b = k >> 12;
                            if (hostByPos.containsKey(b) && visited.add(b)) queue.add(b);
                        }
                    }
                }
            }
            grid.spans.addAll(gridSpans);
            for (Discharges d : carried) {
                boolean mine = false;
                for (Discharges.Arc arc : d.arcs()) if (gridKeys.contains(arc.keyA)) { mine = true; break; }
                if (mine) {
                    d.retain(gridKeys);
                    grid.discharges = d;
                    carried.remove(d);
                    break;
                }
            }
            grids.add(grid);
        }
        linkCoils(grids);
        // Take over what did not change, so that work on one line does not disturb the others.
        Map<Long, Grid> before = new HashMap<>();
        Map<Long, Double> amps = new HashMap<>();
        for (Grid old : gridsByDim.getOrDefault(dim, List.of())) {
            before.put(old.print, old);
            amps.putAll(old.windingAmps);
        }
        for (Grid grid : grids) {
            grid.print = print(grid);
            grid.windingAmps.putAll(amps);
            Grid old = before.get(grid.print);
            if (old == null) continue;
            grid.exposed = old.exposed;
            grid.exposedEnv = old.exposedEnv;
            grid.exposedAge = old.exposedAge;
            grid.warmStart = old.warmStart;
            grid.liveVolts = old.liveVolts;
            grid.assembly = old.assembly;
            grid.solution = old.solution;
            grid.coils = old.coils;
            grid.currents = old.currents;
            grid.frequency = old.frequency;
        }
        gridsByDim.put(dim, grids);
        int devices = grids.stream().mapToInt(g -> g.devices.size()).sum();
        int hosts = grids.stream().mapToInt(g -> g.hosts.size()).sum();
        LOGGER.debug("[REE] rebuilt dim {}: {} grid(s), {} host(s), {} device(s)",
                dim, grids.size(), hosts, devices);
    }

    // ------------------------------------------------------------------
    // Magnetism between networks, fields, readings
    // ------------------------------------------------------------------

    /** What keeps a galvanically separate part near earth potential, ohms. */
    private static final double ISLAND_OHMS = 1e7;

    private static long windingKey(Winding w) { return w.keyA() * 31 + w.keyB(); }

    private static long print(Grid g) {
        long h = CircuitAssembler.fingerprint(g.hosts, g.devices);
        for (WireSpan s : g.spans) h = h * 31 + s.hashCode();
        return h;
    }

    /** Networks whose coils act on each other are one circuit, though no wire joins them. */
    private static void linkCoils(List<Grid> grids) {
        List<Grid> wound = new ArrayList<>();
        for (Grid g : grids) if (magnetics(g).hasWinding()) wound.add(g);
        for (int i = 0; i < wound.size(); i++) {
            Grid g = wound.get(i);
            for (int j = i + 1; j < wound.size(); j++) {
                Grid o = wound.get(j);
                if (!MagneticAssembler.linked(magnetics(g), magnetics(o))) continue;
                g.hosts.addAll(o.hosts);
                g.devices.addAll(o.devices);
                g.spans.addAll(o.spans);
                if (g.discharges.isEmpty()) g.discharges = o.discharges;
                g.magnetics = null;
                grids.remove(o);
                wound.remove(j);
                j = i; // the larger network may reach coils it did not before
            }
        }
    }

    /** A coil (with its core) seen from outside: two poles {@code half} to either side of the centre. */
    private record FieldSource(double[] centre, double[] dir, double half, double radius, double peak, double mean) {}

    private static List<FieldSource> magnetsOf(MagneticModel mag, List<Winding> injected, List<int[]> magnets, Circuit.Solution s) {
        if (!s.isValid() || !s.isTransient()) return List.of();
        List<FieldSource> out = new ArrayList<>();
        for (int[] m : magnets) {
            Winding w = injected.get(m[0]);
            Winding.Shape sh = w.shape();
            if (sh == null) continue;
            double perAmpTurn = Math.PI * sh.radiusM() * sh.radiusM(), limit = Double.POSITIVE_INFINITY;
            double half = sh.lengthM() / 2;
            if (w.coreId() >= 0 && !sh.closed()) {
                MagneticCore c = mag.cores().get(w.coreId());
                perAmpTurn = sh.areaM2() * MagneticAssembler.outsideGain(w);
                limit = IronMaterial.B_SAT * c.volumeM3() / IronMaterial.MU0;
                half = Math.max(half, sh.pathM() / 2);
            }
            double sign = w.turns() < 0 ? -1 : 1;
            double peak = Math.max(-limit, Math.min(limit, sign * s.currentSumPeak(m[1]) * perAmpTurn));
            double mean = Math.max(-limit, Math.min(limit, sign * s.currentSumMean(m[1]) * perAmpTurn));
            if (Math.abs(peak) > 1e-9) out.add(new FieldSource(sh.centre(), sh.dir(), half, sh.radiusM(), peak, mean));
        }
        return out;
    }

    private static double[][] spanCurrents(Grid g, CircuitAssembler.Assembly a, Circuit.Solution s) {
        g.crest = -1;
        if (!s.isValid() || s.samples() == 0 || g.spans.isEmpty()) return new double[0][];
        int[] comp = a.linkComponents();
        int strongest = -1;
        for (int i = 0; i < g.spans.size(); i++) {
            if (comp[i] >= 0 && (strongest < 0 || s.componentCurrentPeak(comp[i]) > s.componentCurrentPeak(comp[strongest]))) strongest = i;
        }
        if (strongest < 0) return new double[0][];
        Component.Resistor r = (Component.Resistor) a.circuit().component(comp[strongest]);
        double top = -1;
        for (int q = 0; q < s.samples(); q++) {
            double v = Math.abs(s.voltageAt(r.a(), r.b(), q));
            if (v > top) { top = v; g.crest = q; }
        }
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < g.spans.size(); i++) {
            if (comp[i] < 0) continue;
            Component.Resistor c = (Component.Resistor) a.circuit().component(comp[i]);
            double amps = s.voltageAt(c.a(), c.b(), g.crest) / c.ohms();
            if (Math.abs(amps) < 0.05) continue;
            double[] p = g.spans.get(i).pointAt(0), q = g.spans.get(i).pointAt(1);
            out.add(new double[]{p[0], p[1], p[2], q[0], q[1], q[2], amps});
        }
        return out.toArray(new double[0][]);
    }

    /** Field of a straight piece of wire, added to {@code b}. */
    private static void biotSavart(double[] c, double x, double y, double z, double[] b) {
        double dx = c[3] - c[0], dy = c[4] - c[1], dz = c[5] - c[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return;
        dx /= len; dy /= len; dz /= len;
        double rx = x - c[0], ry = y - c[1], rz = z - c[2];
        double t = rx * dx + ry * dy + rz * dz;
        double nx = dy * rz - dz * ry, ny = dz * rx - dx * rz, nz = dx * ry - dy * rx; // d × r, length = distance
        double d2 = Math.max(nx * nx + ny * ny + nz * nz, 2.5e-5);
        double k = 1e-7 * c[6] / d2 * (t / Math.sqrt(t * t + d2) + (len - t) / Math.sqrt((len - t) * (len - t) + d2));
        b[0] += k * nx; b[1] += k * ny; b[2] += k * nz;
    }

    /** Field of every coil of the world within reach, added to {@code b}. */
    private void coilField(World world, double x, double y, double z, boolean mean, double[] b) {
        for (Grid g : gridsByDim.getOrDefault(world.provider.getDimension(), List.of())) {
            for (FieldSource s : g.coils) {
                double cx = x - s.centre[0], cy = y - s.centre[1], cz = z - s.centre[2];
                if (cx * cx + cy * cy + cz * cz > 32 * 32) continue;
                double q = 1e-7 * (mean ? s.mean : s.peak) / (2 * s.half);
                for (int side = -1; side <= 1; side += 2) {
                    double rx = cx - side * s.half * s.dir[0], ry = cy - side * s.half * s.dir[1], rz = cz - side * s.half * s.dir[2];
                    double r2 = rx * rx + ry * ry + rz * rz + s.radius * s.radius;
                    double k = side * q / (r2 * Math.sqrt(r2));
                    b[0] += k * rx; b[1] += k * ry; b[2] += k * rz;
                }
            }
        }
    }

    /** Magnetic field (T, at the crest of the current) at a point: coils, cores and free wires. */
    public double[] fieldAt(World world, double x, double y, double z) {
        double[] b = new double[3];
        coilField(world, x, y, z, false, b);
        for (Grid g : gridsByDim.getOrDefault(world.provider.getDimension(), List.of())) for (double[] c : g.currents) {
            double mx = (c[0] + c[3]) / 2 - x, my = (c[1] + c[4]) / 2 - y, mz = (c[2] + c[5]) / 2 - z;
            if (mx * mx + my * my + mz * mz < 24 * 24) biotSavart(c, x, y, z, b);
        }
        return b;
    }

    /**
     * What a meter shows on a conductor: volts against the other probe (or earth), the current in the
     * wire, the frequency of its network, how many devices and unknowns that network has, and the power
     * all its sources give. {@code joined}: a wire path or a coil pair puts both probes in one network.
     */
    public record Reading(double voltsRms, double voltsMean, double voltsPeak, double ampsRms, double ampsPeak,
                          double frequencyHz, int devices, int nodes, double sourceWatts, boolean joined, double solveMillis) {}

    /** Reading at a conductor cell or free wire end; {@code span} -1 or the free wire whose current is wanted. Null: not in a live network. */
    public Reading read(World world, long key, long reference, int span) {
        for (Grid g : gridsByDim.getOrDefault(world.provider.getDimension(), List.of())) {
            if (g.assembly == null || g.solution == null || !g.solution.isValid()) continue;
            Integer n = g.assembly.cellToNode().get(key);
            if (n == null) {
                Reading turn = readTurn(g, key, reference);
                if (turn != null) return turn;
                continue;
            }
            Integer ref = reference == CircuitAssembler.EARTH ? Integer.valueOf(0) : g.assembly.cellToNode().get(reference);
            boolean joined = ref != null;
            int r = joined ? ref : 0;
            Circuit.Solution s = g.solution;
            double rms = 0, peak = 0;
            int comp = -1;
            for (int i = 0; i < g.spans.size() && span >= 0; i++) {
                if (g.spans.get(i).id() == span && i < g.assembly.linkComponents().length) comp = g.assembly.linkComponents()[i];
            }
            if (comp >= 0) {
                rms = s.componentCurrentRms(comp);
                peak = s.componentCurrentPeak(comp);
            } else {
                for (CircuitAssembler.ConductorEdge e : g.assembly.conductorEdges()) {
                    if (e.keyA() != key && e.keyB() != key || e.edge() < 0) continue;
                    int c = g.assembly.edgeGroups().get(e.edge()).componentIndex();
                    rms = Math.max(rms, s.componentCurrentRms(c));
                    peak = Math.max(peak, s.componentCurrentPeak(c));
                }
            }
            return new Reading(s.voltageAcross(n, r), s.voltageMean(n, r), s.voltagePeak(n, r), rms, peak,
                    g.frequency, g.devices.size(), g.assembly.circuit().nodeCount(), sourceWatts(g), joined, g.millis);
        }
        return null;
    }

    private static double sourceWatts(Grid g) {
        double watts = 0;
        Circuit c = g.assembly.circuit();
        for (int i = 0; i < c.componentCount(); i++) {
            if (c.component(i) instanceof Component.VoltageSource || c.component(i) instanceof Component.CurrentSource) {
                watts += Math.max(0, -g.solution.componentPower(i));
            }
        }
        return watts;
    }

    /** A turn inside a coil has no node of its own: its voltage lies between the coil's ends by the share of wire. */
    private static Reading readTurn(Grid g, long key, long reference) {
        double[] at = WireSpan.centre(key);
        for (int w = 0; w < g.windings.size(); w++) {
            Winding wd = g.windings.get(w);
            if (wd.shape() == null || wd.shape().course() == null) continue;
            double[][] p = wd.shape().course();
            int best = -1;
            double near = 0.01 * 0.01;
            for (int i = 0; i < p.length; i++) {
                double dx = p[i][0] - at[0], dy = p[i][1] - at[1], dz = p[i][2] - at[2], d = dx * dx + dy * dy + dz * dz;
                if (d < near) { near = d; best = i; }
            }
            Integer a = g.assembly.cellToNode().get(wd.keyA()), b = g.assembly.cellToNode().get(wd.keyB());
            if (best < 0 || a == null || b == null) continue;
            Integer ref = reference == CircuitAssembler.EARTH ? Integer.valueOf(0) : g.assembly.cellToNode().get(reference);
            int r = ref == null ? 0 : ref;
            Circuit.Solution s = g.solution;
            double t = best / (double) Math.max(1, p.length - 1);
            int c = g.windingComps.get(w);
            return new Reading(tap(s.voltageAcross(a, r), s.voltageAcross(b, r), s.voltageAcross(a, b), t),
                    s.voltageMean(a, r) * (1 - t) + s.voltageMean(b, r) * t,
                    tap(s.voltagePeak(a, r), s.voltagePeak(b, r), s.voltagePeak(a, b), t),
                    s.componentCurrentRms(c), s.componentCurrentPeak(c), g.frequency, g.devices.size(),
                    g.assembly.circuit().nodeCount(), sourceWatts(g), ref != null, g.millis);
        }
        return null;
    }

    /** Size of the voltage at share {@code t} between ends of sizes {@code a} and {@code b} that differ by {@code across}. */
    private static double tap(double a, double b, double across, double t) {
        a = Math.abs(a);
        b = Math.abs(b);
        across = Math.abs(across);
        boolean opposite = Math.abs(a + b - across) < Math.abs(Math.abs(a - b) - across);
        return Math.abs(a * (1 - t) + (opposite ? -b : b) * t);
    }

    // ------------------------------------------------------------------
    // Diagnostics (tests)
    // ------------------------------------------------------------------

    /** Number of independent grids currently tracked in a dimension. */
    public int gridCount(int dim) {
        List<Grid> g = gridsByDim.get(dim);
        return g == null ? 0 : g.size();
    }
}

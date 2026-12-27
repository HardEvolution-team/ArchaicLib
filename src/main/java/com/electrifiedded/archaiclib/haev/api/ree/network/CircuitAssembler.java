package com.electrifiedded.archaiclib.haev.api.ree.network;

import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a set of wire hosts and devices into a solvable {@link Circuit}, purely — no World access,
 * so it is unit-testable.
 *
 * <p><b>Copper resistance at ANY length.</b> Every conductor voxel is joined to its
 * contact-neighbours by a real {@link #RESISTANCE_PER_VOXEL} resistor. A raw 3000-voxel line would
 * need a 3000×3000 dense MNA solve — so before stamping, the root graph is <b>series-reduced</b>:
 * any interior run node (degree 2, not a junction/device terminal/coil attachment) is absorbed and
 * its two edges replaced by one equivalent resistor whose resistance is the exact series sum. A
 * kilometre-long straight line collapses to ONE resistor; voltages, currents and delivered power
 * stay mathematically identical to the unreduced solve. Absorbed segments remember the reduced
 * edge carrying them ({@code members}), so per-segment I²R heating keeps working at any length.
 *
 * <p><b>Safety valves.</b> Device terminals, coil attachment cells ({@code protectedCells}) and
 * ground are never absorbed. Grids above {@link #NODE_CAP} raw voxels — or pathological meshes
 * surviving reduction above {@link #POST_REDUCTION_CAP} nodes — fall back to ideal fusion
 * (zero-resistance nets) rather than stalling the server.
 */
public final class CircuitAssembler {

    /** Copper resistance of one pixel step of the default wire material, ohms. */
    public static final double RESISTANCE_PER_VOXEL =
            com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial.COPPER.resistanceOfSegment(
                    com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial.VOXEL_SIZE_M);

    /** Above this many raw conductor voxels a grid skips reduction and goes straight to ideal fusion. */
    public static final int NODE_CAP = 60_000;

    /** If more than this many nodes survive reduction, fall back to ideal fusion. */
    public static final int POST_REDUCTION_CAP = 2000;

    /**
     * One copper-mode adjacency: face-adjacent fusable conductor cells joined by {@code ohms}.
     * {@code edge} indexes into {@link Assembly#edgeGroups()} — the reduced edge carrying this
     * segment's current (-1 if the segment ended up in a dropped closed stub).
     */
    public record ConductorEdge(long keyA, long keyB, double ohms, int edge) {}

    /**
     * A post-reduction equivalent resistor: what is actually stamped into the circuit.
     * {@code componentIndex} addresses it in {@link Circuit.Solution}'s per-component statistics
     * (true RMS current for I²R heating, even under AC or pulsed drive).
     */
    public record EdgeGroup(int nodeA, int nodeB, double ohmsEq, int componentIndex) {}

    public record Assembly(Circuit circuit, double frequency,
                           List<IReeDevice> devices, List<Map<String, Integer>> deviceTerminalNodes,
                           Map<Long, Integer> cellToNode, List<ConductorEdge> conductorEdges,
                           List<EdgeGroup> edgeGroups, int[] linkComponents) {

        public Assembly(Circuit circuit, double frequency, List<IReeDevice> devices,
                        List<Map<String, Integer>> deviceTerminalNodes, Map<Long, Integer> cellToNode,
                        List<ConductorEdge> conductorEdges, List<EdgeGroup> edgeGroups) {
            this(circuit, frequency, devices, deviceTerminalNodes, cellToNode, conductorEdges, edgeGroups, new int[0]);
        }
    }

    /** {@link Link#keyB} value meaning "earth" (the grid reference node 0). */
    public static final long EARTH = Long.MIN_VALUE;

    /**
     * An extra resistive connection between two conductor cells (or a cell and {@link #EARTH}):
     * free-angle spans, arc channels, water leakage. Its endpoints are never series-absorbed, so each
     * link is stamped as its own component ({@link Assembly#linkComponents}, -1 if not stamped).
     */
    public record Link(long keyA, long keyB, double ohms, Component.SparkGap gap) {
        public Link(long keyA, long keyB, double ohms) { this(keyA, keyB, ohms, null); }
    }

    public static long cellKey(long blockPos, int x, int y, int z) {
        int cell = (x & 0xF) | ((y & 0xF) << 4) | ((z & 0xF) << 8);
        return (blockPos << 12) | (cell & 0xFFFL);
    }

    private static long posKey(long blockPos, int x, int y, int z) {
        return (blockPos << 12) | ((x & 0xF) | ((y & 0xF) << 4) | ((z & 0xF) << 8));
    }

    private CircuitAssembler() {}

    private record GlobalVoxel(long pos, WireVoxel voxel) {}

    public static Assembly assemble(List<? extends IWireHost> hosts, List<IReeDevice> devices) {
        return assemble(hosts, devices, java.util.Set.of(), java.util.Set.of());
    }

    public static Assembly assemble(List<? extends IWireHost> hosts, List<IReeDevice> devices,
                                    java.util.Set<Long> excludedCells) {
        return assemble(hosts, devices, excludedCells, java.util.Set.of());
    }

    /**
     * Assemble the copper circuit. {@code excludedCells} (coil interiors) leave the conductor set
     * entirely; {@code protectedCells} (coil attachment points) stay AND are never absorbed.
     */
    public static Assembly assemble(List<? extends IWireHost> hosts, List<IReeDevice> devices,
                                    Set<Long> excludedCells, Set<Long> protectedCells) {
        return assemble(hosts, devices, excludedCells, protectedCells, List.of());
    }

    /** As above plus extra {@link Link}s (spans, arcs, leakage). */
    public static Assembly assemble(List<? extends IWireHost> hosts, List<IReeDevice> devices,
                                    Set<Long> excludedCells, Set<Long> protectedCells, List<Link> links) {
        return assemble(hosts, devices, excludedCells, protectedCells, links, null);
    }

    /**
     * As above, reusing {@code cache} when the grid's copper is unchanged. The topology (union-find,
     * series reduction, node numbering) depends only on the voxels, the device terminals and which
     * cells are pinned (coil leads, link ends) — not on any value — so a grid that solves every
     * 4 ticks re-does it only when something actually moved. Values (resistances of links, every
     * device's stamp) are applied fresh each call.
     */
    public static Assembly assemble(List<? extends IWireHost> hosts, List<IReeDevice> devices,
                                    Set<Long> excludedCells, Set<Long> protectedCells, List<Link> links,
                                    TopologyCache cache) {
        long[] ends = linkEnds(links);
        Topology topo;
        if (cache != null) {
            long fp = fingerprint(hosts, devices);
            if (cache.topology != null && cache.fingerprint == fp && contains(cache.linkEnds, ends)
                    && cache.excluded.equals(excludedCells) && cache.protectedCells.equals(protectedCells)) {
                topo = cache.topology;
                cache.hits++;
            } else {
                // An arc root wandering along a wire comes back to where it was: keep a few old ends.
                Set<Long> prot = protectedCells;
                if (cache.topology != null && cache.fingerprint == fp && cache.linkEnds.length < ends.length + 64) {
                    long[] all = java.util.stream.LongStream.concat(Arrays.stream(ends), Arrays.stream(cache.linkEnds)).distinct().sorted().toArray();
                    prot = new HashSet<>(protectedCells);
                    for (long k : all) prot.add(k);
                    ends = all;
                }
                topo = topology(hosts, devices, excludedCells, prot, links);
                cache.topology = topo;
                cache.fingerprint = fp;
                cache.linkEnds = ends;
                cache.excluded = Set.copyOf(excludedCells);
                cache.protectedCells = Set.copyOf(protectedCells);
                cache.misses++;
            }
        } else {
            topo = topology(hosts, devices, excludedCells, protectedCells, links);
        }
        return stamp(topo, devices, links);
    }

    /** Per-grid memo of the last topology; owned by the caller (one per grid). */
    public static final class TopologyCache {
        long fingerprint;
        long[] linkEnds;
        Set<Long> excluded = Set.of(), protectedCells = Set.of();
        Topology topology;
        public int hits, misses;
    }

    /** Value-free result of the copper analysis: everything {@link #stamp} needs. */
    private record Topology(int nodeCount, List<EdgeGroup> groups, List<ConductorEdge> conductorEdges,
                            Map<Long, Integer> cellToNode, List<Map<String, Integer>> deviceNodes) {}

    private static long[] linkEnds(List<Link> links) {
        // Mid-air ends of free wires exist only in the links and do not shape the copper.
        Set<Long> out = new HashSet<>();
        for (Link l : links) for (long k : new long[]{l.keyA(), l.keyB()}) {
            if (k != EARTH && !com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan.isFree(k)) out.add(k);
        }
        return out.stream().mapToLong(Long::longValue).sorted().toArray();
    }

    /** Whether every one of {@code part} is in {@code all} (both sorted). */
    private static boolean contains(long[] all, long[] part) {
        for (long k : part) if (Arrays.binarySearch(all, k) < 0) return false;
        return true;
    }

    /** Order-independent hash of every voxel and every device terminal of the grid. */
    static long fingerprint(List<? extends IWireHost> hosts, List<IReeDevice> devices) {
        long h = 0x9E3779B97F4A7C15L ^ hosts.size();
        for (IWireHost host : hosts) {
            long p = host.wirePos().toLong();
            long sum = 0;
            Set<WireVoxel> vs = host.wireVoxels();
            for (WireVoxel v : vs) sum += mix((v.hashCode() | (long) v.storedContacts() << 20) * 0x100000001B3L + p);
            h = h * 31 + mix(p ^ sum ^ ((long) vs.size() << 40));
        }
        for (IReeDevice d : devices) {
            h = h * 31 + System.identityHashCode(d);
            for (IReeDevice.Terminal t : d.terminals()) {
                h = h * 31 + mix(d.terminalPos(t).toLong() ^ ((long) t.socket().hashCode() << 20)
                        ^ t.name().hashCode() ^ ((long) (t.polarity() == null ? -1 : t.polarity().ordinal()) << 60));
            }
        }
        return h;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }

    /** Fresh circuit from a topology: reduced copper, links, then every device's stamp. */
    private static Assembly stamp(Topology topo, List<IReeDevice> devices, List<Link> links) {
        Circuit circuit = new Circuit(Math.max(1, topo.nodeCount()));
        for (EdgeGroup g : topo.groups()) circuit.addComponent(new Component.Resistor(g.nodeA(), g.nodeB(), g.ohmsEq()));
        Map<Long, Integer> cellToNode = links.isEmpty() ? topo.cellToNode() : new HashMap<>(topo.cellToNode());

        // Extra links (spans, arcs, leakage) between protected cells.
        int[] linkComp = new int[links.size()];
        for (int i = 0; i < links.size(); i++) {
            Link l = links.get(i);
            // Free span nodes (mid-air / block-face anchors) exist only through their links.
            for (long k : new long[]{l.keyA(), l.keyB()}) {
                if (k != EARTH && !cellToNode.containsKey(k)
                        && com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan.isFree(k)) {
                    cellToNode.put(k, circuit.newInternalNode());
                }
            }
            Integer na = cellToNode.get(l.keyA());
            Integer nb = l.keyB() == EARTH ? Integer.valueOf(0) : cellToNode.get(l.keyB());
            linkComp[i] = -1;
            if (na == null || nb == null || na.intValue() == nb.intValue() || !(l.ohms() > 0)) continue;
            linkComp[i] = circuit.addComponent(l.gap() != null ? l.gap().withNodes(na, nb)
                    : new Component.Resistor(na, nb, l.ohms()));
            circuit.observe(na);
            circuit.observe(nb);
        }

        double frequency = 0;
        for (IReeDevice d : devices) frequency = Math.max(frequency, d.driveFrequency());

        List<Map<String, Integer>> deviceNodes = new ArrayList<>(devices.size());
        for (int i = 0; i < devices.size(); i++) {
            Map<String, Integer> tnodes = new HashMap<>(topo.deviceNodes().get(i));
            for (Integer node : tnodes.values()) circuit.observe(node);
            devices.get(i).stamp(circuit, tnodes);
            deviceNodes.add(tnodes);
        }
        return new Assembly(circuit, frequency, devices, deviceNodes, cellToNode,
                topo.conductorEdges(), topo.groups(), linkComp);
    }

    private static Topology topology(List<? extends IWireHost> hosts, List<IReeDevice> devices,
                                     Set<Long> excludedCells, Set<Long> protectedCells, List<Link> links) {
        if (!links.isEmpty()) {
            Set<Long> prot = new HashSet<>(protectedCells);
            for (Link l : links) { prot.add(l.keyA()); if (l.keyB() != EARTH) prot.add(l.keyB()); }
            protectedCells = prot;
        }
        // --- 1. Collect every voxel and give it a union-find id (original proven logic). ---
        Map<GlobalVoxel, Integer> id = new HashMap<>();
        List<GlobalVoxel> all = new ArrayList<>();
        for (IWireHost host : hosts) {
            long p = host.wirePos().toLong();
            for (WireVoxel v : host.wireVoxels()) {
                if (v.isIron()) continue;
                if (excludedCells.contains(cellKey(p, v.x(), v.y(), v.z()))) continue;
                GlobalVoxel gv = new GlobalVoxel(p, v);
                if (id.putIfAbsent(gv, all.size()) == null) all.add(gv);
            }
        }
        for (IReeDevice d : devices) {
            for (IReeDevice.Terminal t : d.terminals()) {
                GlobalVoxel gv = new GlobalVoxel(d.terminalPos(t).toLong(), t.socket());
                if (id.putIfAbsent(gv, all.size()) == null) all.add(gv);
            }
        }
        int n = all.size();
        boolean ideal = n > NODE_CAP;

        // --- 2. Node identity: co-location + contact-reciprocal adjacency ---
        UnionFind uf = new UnionFind(n);
        Map<Long, List<Integer>> cellIndex = new HashMap<>();
        for (int i = 0; i < n; i++) {
            GlobalVoxel gv = all.get(i);
            cellIndex.computeIfAbsent(posKey(gv.pos(), gv.voxel().x(), gv.voxel().y(), gv.voxel().z()),
                    k -> new ArrayList<>()).add(i);
        }
        for (int i = 0; i < n; i++) {
            GlobalVoxel gv = all.get(i);
            WireVoxel v = gv.voxel();
            for (int other : cellIndex.get(posKey(gv.pos(), v.x(), v.y(), v.z()))) {
                if (other != i && v.fusesWith(all.get(other).voxel())) uf.union(i, other);
            }
        }
        List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            GlobalVoxel gv = all.get(i);
            WireVoxel v = gv.voxel();
            for (EnumFacing face : EnumFacing.VALUES) {
                for (int nb : neighbourIndices(cellIndex, gv.pos(), v, face)) {
                    WireVoxel other = all.get(nb).voxel();
                    if (!v.connects(face) || !other.connects(face.getOpposite()) || !v.fusesWith(other)) continue;
                    if (i < nb) pairs.add(new int[]{i, nb});
                }
            }
        }


        // --- 3. Root graph ---
        int[] rootOf = new int[n];
        for (int i = 0; i < n; i++) rootOf[i] = uf.find(i);

        List<Long> keys = cellKeys(all);
        boolean[] protectedRoot = new boolean[n];
        for (IReeDevice d : devices) {
            for (IReeDevice.Terminal t : d.terminals()) {
                Integer vid = id.get(new GlobalVoxel(d.terminalPos(t).toLong(), t.socket()));
                if (vid != null) protectedRoot[rootOf[vid]] = true;
            }
        }
        if (!protectedCells.isEmpty()) {
            for (int i = 0; i < n; i++) {
                if (protectedCells.contains(keys.get(i))) protectedRoot[rootOf[i]] = true;
            }
        }

        // --- 4. Series reduction (copper mode only) ---
        List<SEdge> edges = new ArrayList<>();
        Map<Integer, List<SEdge>> adj = new HashMap<>();
        boolean[] removedRoot = new boolean[n];
        int[] absorbedInto = new int[n];
        for (int r = 0; r < n; r++) absorbedInto[r] = r;

        if (!ideal) {
            for (int[] p : pairs) {
                int ra = rootOf[p[0]], rb = rootOf[p[1]];
                if (ra == rb) continue;
                SEdge e = new SEdge(ra, rb, RESISTANCE_PER_VOXEL);
                e.members.add(p);
                edges.add(e);
                adj.computeIfAbsent(ra, k -> new ArrayList<>()).add(e);
                if (rb != ra) adj.computeIfAbsent(rb, k -> new ArrayList<>()).add(e);
            }


            Deque<Integer> queue = new ArrayDeque<>();
            for (int r = 0; r < n; r++) if (rootOf[r] == r && !protectedRoot[r]) queue.push(r);

            while (!queue.isEmpty()) {
                int v = queue.pop();
                if (removedRoot[v] || protectedRoot[v]) continue;

                List<SEdge> live = new ArrayList<>();
                for (SEdge e : adj.getOrDefault(v, List.of())) {
                    if (e.dead) continue;
                    int other = e.other(v);
                    if (removedRoot[other]) continue;
                    live.add(e);
                }
                Set<Integer> distinct = new HashSet<>();
                for (SEdge e : live) distinct.add(e.other(v));


                if (distinct.isEmpty()) continue;
                if (distinct.size() == 1) {
                    // TWO+ parallel edges to the SAME neighbour = a closed ring stub hanging off
                    // one net: drop it. A SINGLE edge = a real leaf connection (strand end, splice)
                    // and MUST survive.
                    if (live.size() >= 2) for (SEdge e : live) e.dead = true;
                    continue;
                }
                if (distinct.size() != 2) continue; // leaf or junction — keep

                var it = distinct.iterator();
                int a = it.next(), b = it.next();
                SEdge merged = new SEdge(a, b, 0);
                for (SEdge e : live) {
                    merged.r += e.r;
                    e.dead = true;
                    merged.members.addAll(e.members);
                }
                removedRoot[v] = true;
                absorbedInto[v] = a;
                if (a != b) {
                    edges.add(merged);
                    adj.computeIfAbsent(a, k -> new ArrayList<>()).add(merged);
                    adj.computeIfAbsent(b, k -> new ArrayList<>()).add(merged);
                    if (!protectedRoot[a]) queue.push(a);
                    if (!protectedRoot[b]) queue.push(b);
                }
            }

            Set<Integer> liveRoots = new HashSet<>();
            for (int r = 0; r < n; r++) if (!removedRoot[r]) liveRoots.add(finalRoot(absorbedInto, r));
            if (liveRoots.size() > POST_REDUCTION_CAP) ideal = true;
        }

        // --- 5. Ground, node numbering ---
        int groundRoot = -1;
        outer:
        for (IReeDevice d : devices) {
            for (IReeDevice.Terminal t : d.terminals()) {
                if (t.polarity() != Polarity.NEGATIVE) continue;
                Integer vid = id.get(new GlobalVoxel(d.terminalPos(t).toLong(), t.socket()));
                if (vid == null) continue;
                groundRoot = absorbedInto == null || ideal
                        ? rootOf[vid]
                        : finalRoot(absorbedInto, rootOf[vid]);
                break outer;
            }
        }
        // No polarized (−) terminal anywhere: reference the first device terminal instead, so the
        // grid never floats on gmin alone (a badly conditioned matrix).
        if (groundRoot < 0) {
            outer2:
            for (IReeDevice d : devices) {
                for (IReeDevice.Terminal t : d.terminals()) {
                    Integer vid = id.get(new GlobalVoxel(d.terminalPos(t).toLong(), t.socket()));
                    if (vid == null) continue;
                    groundRoot = ideal ? rootOf[vid] : finalRoot(absorbedInto, rootOf[vid]);
                    break outer2;
                }
            }
        }
        Map<Integer, Integer> rootNode = new HashMap<>();
        int next = 1;
        if (ideal) {
            // Ideal fusion: every contact-connected pair unions its roots — whole runs become nets.
            // Ground is keyed by its POST-union net, otherwise node 0 could end up unused.
            for (int[] p : pairs) uf.union(rootOf[p[0]], rootOf[p[1]]);
            if (groundRoot >= 0) rootNode.put(uf.find(groundRoot), 0);
            for (int r = 0; r < n; r++) {
                if (rootOf[r] != r) continue;
                int rr = uf.find(r);
                if (!rootNode.containsKey(rr)) rootNode.put(rr, next++);
            }
        } else {
            if (groundRoot >= 0) rootNode.put(groundRoot, 0);
            for (int r = 0; r < n; r++) {
                if (!removedRoot[r] && !rootNode.containsKey(r)) rootNode.put(r, next++);
            }
        }
        // --- 6. Copper resistors (reduced equivalents), in stamping order ---
        List<EdgeGroup> groupsOut = new ArrayList<>();
        List<ConductorEdge> conductorEdges = new ArrayList<>();
        if (!ideal) {
            for (SEdge e : edges) {
                if (e.dead || e.stampedIndex >= 0) continue;
                int na = nodeAbs(rootNode, absorbedInto, finalRoot(absorbedInto, e.a));
                int nb = nodeAbs(rootNode, absorbedInto, finalRoot(absorbedInto, e.b));
                if (na == nb) continue;
                e.stampedIndex = groupsOut.size();
                // Resistors are the first components stamped, so the index is the group's.
                groupsOut.add(new EdgeGroup(na, nb, e.r, groupsOut.size()));
            }
            for (SEdge e : edges) {
                if (e.stampedIndex < 0) continue;
                for (int[] p : e.members) {
                    conductorEdges.add(new ConductorEdge(keys.get(p[0]),
                            keys.get(p[1]), RESISTANCE_PER_VOXEL, e.stampedIndex));
                }
            }
        }

        // --- 7. cellToNode for EVERY collected voxel ---
        Map<Long, Integer> cellToNode = new HashMap<>();
        for (int i = 0; i < n; i++) {
            GlobalVoxel gv = all.get(i);
            long key = cellKey(gv.pos(), gv.voxel().x(), gv.voxel().y(), gv.voxel().z());
            int r = ideal ? uf.find(rootOf[i]) : finalRoot(absorbedInto, rootOf[i]);
            Integer node = rootNode.get(r);
            if (node == null && !ideal) node = nodeAbs(rootNode, absorbedInto, r);
            cellToNode.putIfAbsent(key, node == null ? 0 : node);
        }

        List<Map<String, Integer>> deviceNodes = new ArrayList<>();
        for (IReeDevice d : devices) {
            Map<String, Integer> tnodes = new HashMap<>();
            for (IReeDevice.Terminal t : d.terminals()) {
                GlobalVoxel gv = new GlobalVoxel(d.terminalPos(t).toLong(), t.socket());
                Integer vid = id.get(gv);
                int node = 0;
                if (vid != null) {
                    int r = ideal ? uf.find(rootOf[vid])
                                  : finalRoot(absorbedInto, rootOf[vid]);
                    node = rootNode.containsKey(r)
                            ? rootNode.get(r)
                            : (ideal ? 0 : nodeAbs(rootNode, absorbedInto, r));
                }
                tnodes.put(t.name(), node);
            }
            deviceNodes.add(Map.copyOf(tnodes));
        }
        return new Topology(Math.max(1, next), List.copyOf(groupsOut), List.copyOf(conductorEdges),
                Collections.unmodifiableMap(cellToNode), List.copyOf(deviceNodes));
    }

    private static int removedCount(boolean[] arr) {
        int c = 0;
        for (boolean b : arr) if (b) c++;
        return c;
    }

    private static List<Long> cellKeys(List<GlobalVoxel> all) {
        List<Long> out = new ArrayList<>(all.size());
        for (GlobalVoxel gv : all) {
            out.add(cellKey(gv.pos(), gv.voxel().x(), gv.voxel().y(), gv.voxel().z()));
        }
        return out;
    }

    private static int nodeAbs(Map<Integer, Integer> rootNode, int[] absorbedInto, int r) {
        Integer node = rootNode.get(r);
        while (node == null && absorbedInto[r] != r) {
            r = absorbedInto[r];
            node = rootNode.get(r);
        }
        return node == null ? 0 : node;
    }

    private static int finalRoot(int[] absorbedInto, int r) {
        while (absorbedInto[r] != r) r = absorbedInto[r];
        return r;
    }

    /** Reduction-time edge: endpoints are ROOT ids; members are the original voxel pairs carried. */
    private static final class SEdge {
        final int a, b;
        double r;
        boolean dead;
        int stampedIndex = -1;
        final List<int[]> members = new ArrayList<>();

        SEdge(int a, int b, double r) { this.a = a; this.b = b; this.r = r; }

        int other(int side) { return side == a ? b : a; }
    }

    // ------------------------------------------------------------------
    // Adjacency helpers
    // ------------------------------------------------------------------

    private static List<Integer> neighbourIndices(Map<Long, List<Integer>> cellIndex, long pos,
                                                  WireVoxel v, EnumFacing face) {
        int nx = v.x() + face.getXOffset();
        int ny = v.y() + face.getYOffset();
        int nz = v.z() + face.getZOffset();
        long targetPos = pos;
        if (nx < 0 || nx > 15 || ny < 0 || ny > 15 || nz < 0 || nz > 15) {
            targetPos = BlockPos.fromLong(pos).offset(face).toLong();
            nx = (nx + 16) & 0xF;
            ny = (ny + 16) & 0xF;
            nz = (nz + 16) & 0xF;
        }
        List<Integer> hit = cellIndex.get(posKey(targetPos, nx, ny, nz));
        return hit == null ? List.of() : hit;
    }

    private static final class UnionFind {
        private final int[] parent;
        private final int[] rank;

        UnionFind(int n) {
            parent = new int[n];
            rank = new int[n];
            for (int i = 0; i < n; i++) parent[i] = i;
        }

        int find(int x) {
            while (parent[x] != x) {
                parent[x] = parent[parent[x]];
                x = parent[x];
            }
            return x;
        }

        void union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) return;
            if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; }
            parent[rb] = ra;
            if (rank[ra] == rank[rb]) rank[ra]++;
        }
    }
}

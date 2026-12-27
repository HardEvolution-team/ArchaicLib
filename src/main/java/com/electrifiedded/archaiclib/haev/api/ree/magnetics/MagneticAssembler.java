package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns wire geometry into a {@link MagneticModel}, purely — no World, no circuit solving. This is
 * where electromagnets, transformers, and induction furnaces <em>self-assemble</em>: it finds every
 * iron core (connected runs of {@code IRON} voxels) and every winding (a conductor run that wraps a
 * core, its turns from {@link WindingNumber}), then computes each winding's inductance. Nothing here
 * knows what a "transformer" is — those are just what emerges when the geometry lines up.
 *
 * <p>It runs alongside {@link CircuitAssembler}: that builds the copper circuit and hands back its
 * {@code cellToNode} map, which this uses to attach each winding to the right circuit nodes.
 */
public final class MagneticAssembler {

    private MagneticAssembler() {}

    private static final int S = 16; // voxels per block edge

    /** A conductor or iron cell in global pixel coordinates, including its explicit contact faces. */
    record Cell(long key, int gx, int gy, int gz, WireVoxel voxel) {
        WireVoxel.Kind kind() { return voxel.kind(); }
    }

    /**
     * Build the magnetic model for a grid. {@code hosts} are all wire hosts (device sockets +
     * free-wire), {@code cellToNode} maps each conductor cell key to its circuit node (from
     * {@link CircuitAssembler.Assembly#cellToNode()}).
     */
    /**
     * Build the magnetic model for a grid from wire geometry alone (no circuit needed — this runs
     * <em>before</em> the circuit is assembled so the coil interiors can be excluded from it).
     * {@code hosts} are all wire hosts (device sockets + free-wire).
     */
    public static MagneticModel assemble(List<? extends IWireHost> hosts) { return assemble(hosts, null); }

    /**
     * As above; {@code pins} are cells something is attached to (device terminals, ends of free wires).
     * When they are given, coils with free ends and closed rings count too.
     */
    public static MagneticModel assemble(List<? extends IWireHost> hosts, Set<Long> attached) {
        Set<Long> pins = attached == null ? Set.of() : attached;
        List<Cell> iron = new ArrayList<>();
        List<Cell> copper = new ArrayList<>();
        Map<Long, Cell> ironByKey = new HashMap<>();
        collect(hosts, iron, copper, ironByKey);

        // --- 1. Cores: connected components of iron voxels (face-adjacency), reduced to geometry. ---
        List<MagneticCore> cores = findCores(iron, ironByKey);

        // --- 2. Windings: connected copper runs that wrap a core. Endpoints stay in the copper
        // circuit; interior cells are excluded so the coil is one lumped R+jωL branch, not a chain. ---
        List<Winding> windings = new ArrayList<>();
        Set<Long> interior = new HashSet<>();
        Map<Integer, MagneticCore> coreById = new HashMap<>();
        Map<Long, Integer> coreOf = new HashMap<>();
        for (MagneticCore core : cores) {
            coreById.put(core.id(), core);
            for (long k : core.cellKeys()) coreOf.put(k, core.id());
        }
        Map<Long, Integer> coreAt = new HashMap<>();
        for (Map.Entry<Long, Cell> e : ironByKey.entrySet()) coreAt.put(e.getKey(), coreOf.get(e.getValue().key()));
        Set<Long> wound = new HashSet<>();
        for (List<Cell> path : CoilFinder.chains(copper, pins, attached != null)) {
            List<Long> in = new ArrayList<>();
            Winding w = CoilFinder.coil(path, ironByKey, coreAt, coreById, in);
            if (w == null) continue;
            if (w.coreId() >= 0) w = new Winding(w.coreId(), w.turns(), w.keyA(), w.keyB(), w.resistanceOhms(),
                    w.shape().withClosed(CoilFinder.closed(w, ironByKey)));
            windings.add(w);
            interior.addAll(in);
            for (Cell c : path) wound.add(c.key());
        }
        // Turns that touch each other are no clean walk; around iron they are still told by their shape.
        List<List<Cell>> runs = cores.isEmpty() ? List.of() : copperRuns(copper);
        runs = runs.stream().filter(r -> r.stream().noneMatch(c -> wound.contains(c.key()))).toList();
        for (MagneticCore core : cores) {
            for (List<Cell> run : runs) {
                WindingResult wr = detectWinding(run, core);
                if (wr == null || wr.interiorKeys.stream().anyMatch(pins::contains)) continue;
                windings.add(new Winding(core.id(), wr.turns, wr.keyA, wr.keyB, wr.resistanceOhms));
                interior.addAll(wr.interiorKeys);
            }
        }
        // The flux path of a bent or closed core is its iron, not its outline.
        List<MagneticCore> shaped = new ArrayList<>(cores.size());
        for (MagneticCore c : cores) {
            Winding on = null;
            for (Winding w : windings) if (w.coreId() == c.id() && w.shape() != null) { on = w; break; }
            shaped.add(on == null || c.volumeM3() > 0.6 * c.lengthM() * c.crossSectionM2() ? c
                    : new MagneticCore(c.id(), c.axisPointX(), c.axisPointY(), c.axisPointZ(), c.axisDirX(), c.axisDirY(), c.axisDirZ(),
                    on.shape().pathM(), on.shape().areaM2(), c.volumeM3(), c.cellKeys()));
        }
        return new MagneticModel(shaped, windings, interior, CoilFinder.coupling(windings, ironByKey));
    }

    // ------------------------------------------------------------------
    // Collection
    // ------------------------------------------------------------------

    private static void collect(List<? extends IWireHost> hosts, List<Cell> iron, List<Cell> copper,
                                Map<Long, Cell> ironByKey) {
        for (IWireHost host : hosts) {
            BlockPos bp = host.wirePos();
            long p = bp.toLong();
            int bx = bp.getX() * S, by = bp.getY() * S, bz = bp.getZ() * S;
            for (WireVoxel v : host.wireVoxels()) {
                long key = CircuitAssembler.cellKey(p, v.x(), v.y(), v.z());
                Cell c = new Cell(key, bx + v.x(), by + v.y(), bz + v.z(), v);
                if (v.isIron()) { iron.add(c); ironByKey.put(gkey(c.gx(), c.gy(), c.gz()), c); }
                else copper.add(c);
            }
        }
    }

    // ------------------------------------------------------------------
    // Cores
    // ------------------------------------------------------------------

    private static List<MagneticCore> findCores(List<Cell> iron, Map<Long, Cell> ironByKey) {
        List<MagneticCore> cores = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        int coreId = 0;
        for (Cell start : iron) {
            long sk = gkey(start.gx(), start.gy(), start.gz());
            if (!visited.add(sk)) continue;

            // Flood the connected iron component.
            List<Cell> comp = new ArrayList<>();
            Deque<Cell> queue = new ArrayDeque<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                Cell c = queue.poll();
                comp.add(c);
                for (EnumFacing f : EnumFacing.VALUES) {
                    long nk = gkey(c.gx() + f.getXOffset(), c.gy() + f.getYOffset(), c.gz() + f.getZOffset());
                    Cell n = ironByKey.get(nk);
                    if (n != null && visited.add(nk)) queue.add(n);
                }
            }
            cores.add(reduce(coreId++, comp));
        }
        return cores;
    }

    /** Reduce an iron component to axis + length + cross-section from its bounding box. */
    private static MagneticCore reduce(int id, List<Cell> comp) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        double cx = 0, cy = 0, cz = 0;
        for (Cell c : comp) {
            minX = Math.min(minX, c.gx()); maxX = Math.max(maxX, c.gx());
            minY = Math.min(minY, c.gy()); maxY = Math.max(maxY, c.gy());
            minZ = Math.min(minZ, c.gz()); maxZ = Math.max(maxZ, c.gz());
            cx += c.gx(); cy += c.gy(); cz += c.gz();
        }
        int n = comp.size();
        cx /= n; cy /= n; cz /= n;
        int spanX = maxX - minX + 1, spanY = maxY - minY + 1, spanZ = maxZ - minZ + 1;

        // Axis = the longest span; length is that span, cross-section is the other two spans.
        double dirX = 0, dirY = 0, dirZ = 0;
        int lengthVox, crossA, crossB;
        if (spanX >= spanY && spanX >= spanZ) { dirX = 1; lengthVox = spanX; crossA = spanY; crossB = spanZ; }
        else if (spanY >= spanZ)              { dirY = 1; lengthVox = spanY; crossA = spanX; crossB = spanZ; }
        else                                   { dirZ = 1; lengthVox = spanZ; crossA = spanX; crossB = spanY; }

        double vox = IronMaterial.VOXEL_SIZE;
        double lengthM = lengthVox * vox;
        double crossSectionM2 = crossA * vox * crossB * vox;
        double volumeM3 = n * vox * vox * vox;

        long[] keys = new long[n];
        for (int i = 0; i < n; i++) keys[i] = comp.get(i).key();

        return new MagneticCore(id, cx, cy, cz, dirX, dirY, dirZ,
                lengthM, crossSectionM2, volumeM3, keys);
    }

    /** Whether two coils of different networks act on each other enough to be solved together. */
    public static boolean linked(MagneticModel a, MagneticModel b) {
        for (Winding x : a.windings()) for (Winding y : b.windings()) {
            if (x.shape() != null && y.shape() != null && Math.abs(CoilFinder.airCoupling(x, y)) > 0.002) return true;
        }
        return false;
    }

    /** How much a coil's core strengthens its field outside. */
    public static double outsideGain(Winding w) { return w.shape() == null || w.shape().closed() ? 1 : CoilFinder.gain(w); }

    // ------------------------------------------------------------------
    // Winding turns
    // ------------------------------------------------------------------

    private record WindingResult(double turns, long keyA, long keyB,
                                 double resistanceOhms, List<Long> interiorKeys) {}

    /**
     * Detect a winding of {@code run} around {@code core}. Filters to cells near the axis, orders them
     * spatially, computes the winding number, and returns the path's first/last cell keys as the coil
     * endpoints plus every interior cell key (to be excluded from the copper circuit). Coil resistance
     * is the interior length × the per-voxel copper resistance. Null if it wraps less than half a turn.
     */
    private static WindingResult detectWinding(List<Cell> run, MagneticCore core) {
        // "wrap" = the run's cells that hug the core; the rest of the run are leads out to the circuit.
        List<Cell> wrap = new ArrayList<>();
        double maxR2 = coilRadiusVox(core); maxR2 *= maxR2;
        for (Cell c : run) {
            if (axisDistanceSq(c, core) <= maxR2) wrap.add(c);
        }
        if (wrap.size() < 3) return null;

        List<Cell> ordered = orderCells(wrap, core);
        double turns = WindingNumber.compute(toCurve(ordered),
                core.axisPointX(), core.axisPointY(), core.axisPointZ(),
                core.axisDirX(), core.axisDirY(), core.axisDirZ());
        if (Math.abs(turns) < 0.5) return null;

        // Electrical terminals are where the coil MEETS the rest of the wire, not its geometric ends.
        // A boundary cell is a wrap cell with a face-neighbour that is a lead (run cell outside wrap):
        // that is exactly a lead attach point. Nothing external ever touches an interior cell, so
        // excising interiors can't orphan the leads (the old middle-of-wire endpoints did exactly that).
        Set<Long> wrapKeys = new HashSet<>();
        for (Cell c : wrap) wrapKeys.add(gkey(c.gx(), c.gy(), c.gz()));
        Set<Long> runKeys = new HashSet<>();
        for (Cell c : run) runKeys.add(gkey(c.gx(), c.gy(), c.gz()));

        List<Cell> boundary = new ArrayList<>();
        for (Cell c : wrap) {
            if (touchesLead(c, wrapKeys, runKeys)) boundary.add(c);
        }

        Cell termA, termB;
        if (boundary.size() == 2) {
            termA = boundary.get(0);
            termB = boundary.get(1);
        } else {
            // No (or ambiguous) lead attach points. This is either a decorative floating loop, or —
            // the historically fatal case — a mis-detected fragment of ORDINARY wiring that happens
            // to pass near iron. Excising "interior" cells there severed live power runs and read
            // as "the whole energy network broke". A coil with nowhere to attach carries no current
            // anyway, so refuse: the geometry stays plain conducting wire, the grid stays alive.
            return null;
        }
        if (termA.key() == termB.key()) return null;

        // Interior = wrap cells that are neither terminal; only these leave the copper circuit. By
        // construction they have no lead neighbour, so removing them cannot disconnect anything.
        List<Long> interiorKeys = new ArrayList<>();
        for (Cell c : wrap) {
            if (c.key() != termA.key() && c.key() != termB.key()) interiorKeys.add(c.key());
        }
        double resistanceOhms = wrap.size() * CircuitAssembler.RESISTANCE_PER_VOXEL;
        return new WindingResult(turns, termA.key(), termB.key(), resistanceOhms, interiorKeys);
    }

    /** True if {@code c} (a wrap cell) has a face-neighbour that is a lead (in the run, outside the wrap). */
    private static boolean touchesLead(Cell c, Set<Long> wrapKeys, Set<Long> runKeys) {
        for (EnumFacing f : EnumFacing.VALUES) {
            long nk = gkey(c.gx() + f.getXOffset(), c.gy() + f.getYOffset(), c.gz() + f.getZOffset());
            if (runKeys.contains(nk) && !wrapKeys.contains(nk)) return true;
        }
        return false;
    }

    /** Group copper cells into connected runs by face adjacency (each run is one conductor path). */
    private static List<List<Cell>> copperRuns(List<Cell> copper) {
        Map<Long, Cell> byKey = new HashMap<>();
        for (Cell c : copper) byKey.put(gkey(c.gx(), c.gy(), c.gz()), c);
        List<List<Cell>> runs = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (Cell start : copper) {
            long sk = gkey(start.gx(), start.gy(), start.gz());
            if (!visited.add(sk)) continue;
            List<Cell> run = new ArrayList<>();
            Deque<Cell> queue = new ArrayDeque<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                Cell c = queue.poll();
                run.add(c);
                for (EnumFacing f : EnumFacing.VALUES) {
                    long nk = gkey(c.gx() + f.getXOffset(), c.gy() + f.getYOffset(), c.gz() + f.getZOffset());
                    Cell n = byKey.get(nk);
                    // A winding is an electrical conductor run, not merely touching geometry. Thin
                    // strands only belong to the same coil when their reciprocal face contacts join.
                    if (n != null && c.voxel().connects(f) && n.voxel().connects(f.getOpposite())
                            && c.voxel().fusesWith(n.voxel()) && visited.add(nk)) {
                        queue.add(n);
                    }
                }
            }
            runs.add(run);
        }
        return runs;
    }

    /** How far off-axis a coil may sit and still count as wrapping the core (voxels). */
    private static double coilRadiusVox(MagneticCore core) {
        // Core cross-section radius plus a small clearance for the winding sitting on its surface.
        double areaVox2 = core.crossSectionM2() / (IronMaterial.VOXEL_SIZE * IronMaterial.VOXEL_SIZE);
        double coreR = Math.sqrt(areaVox2 / Math.PI);
        return coreR + 4.0;
    }

    private static double axisDistanceSq(Cell c, MagneticCore core) {
        double rx = c.gx() - core.axisPointX(), ry = c.gy() - core.axisPointY(), rz = c.gz() - core.axisPointZ();
        double along = rx * core.axisDirX() + ry * core.axisDirY() + rz * core.axisDirZ();
        double px = rx - along * core.axisDirX();
        double py = ry - along * core.axisDirY();
        double pz = rz - along * core.axisDirZ();
        return px * px + py * py + pz * pz;
    }

    /**
     * Order coil cells along the core axis. A solenoid advances monotonically along the axis it wraps,
     * so sorting by axial projection reconstructs the true traversal order — robust where a greedy
     * nearest-neighbour walk would jump between adjacent turns (their cells are closer across the gap
     * than along the wire) and undercount the winding number.
     */
    private static List<Cell> orderCells(List<Cell> cells, MagneticCore core) {
        // Primary key: axial position (a solenoid advances monotonically along its axis). Tie-break by
        // angle around the axis so cells sharing an axial slice keep the wrap's angular progression
        // instead of resolving to BFS/insertion order (which would make the winding number jump).
        double[] u = WindingNumber.perpendicular(core.axisDirX(), core.axisDirY(), core.axisDirZ());
        double[] v = WindingNumber.cross(core.axisDirX(), core.axisDirY(), core.axisDirZ(), u[0], u[1], u[2]);
        List<Cell> path = new ArrayList<>(cells);
        path.sort((a, b) -> {
            int byAxis = Double.compare(axialPos(a, core), axialPos(b, core));
            if (byAxis != 0) return byAxis;
            return Double.compare(angleAround(a, core, u, v), angleAround(b, core, u, v));
        });
        return path;
    }

    private static double angleAround(Cell c, MagneticCore core, double[] u, double[] v) {
        double rx = c.gx() - core.axisPointX(), ry = c.gy() - core.axisPointY(), rz = c.gz() - core.axisPointZ();
        double a = rx * u[0] + ry * u[1] + rz * u[2];
        double b = rx * v[0] + ry * v[1] + rz * v[2];
        return Math.atan2(b, a);
    }

    /** Signed distance of a cell along the core axis from the core's axis point. */
    private static double axialPos(Cell c, MagneticCore core) {
        double rx = c.gx() - core.axisPointX();
        double ry = c.gy() - core.axisPointY();
        double rz = c.gz() - core.axisPointZ();
        return rx * core.axisDirX() + ry * core.axisDirY() + rz * core.axisDirZ();
    }

    private static List<WindingNumber.Point> toCurve(List<Cell> cells) {
        List<WindingNumber.Point> pts = new ArrayList<>(cells.size());
        for (Cell c : cells) pts.add(new WindingNumber.Point(c.gx(), c.gy(), c.gz()));
        return pts;
    }

    /** Global-cell dedup key from unbounded pixel coordinates (block pos is implicit). */
    static long gkey(int gx, int gy, int gz) {
        return ((long) (gx & 0x1FFFFF)) | ((long) (gy & 0x1FFFFF) << 21) | ((long) (gz & 0x1FFFFF) << 42);
    }
}

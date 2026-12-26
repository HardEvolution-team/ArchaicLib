package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure geometry planner for a player-facing coil winder. Given an axis-aligned {@link MagneticCore}
 * and the iron cells it spans, produces ONE connected conductor path: geometrically closed square
 * rings hugging the core surface (per-slice fit), serial axial bridges, and two leads that escape
 * the assembler's wrap-detection radius so the coil presents exactly two terminals.
 *
 * <p><b>The three invariants</b> this planner guarantees (each fixes a real failure of the previous
 * design):
 * <ol>
 *   <li><b>Full loops, serial winding.</b> Every ring lays its complete perimeter (the {@code
 *       WindingNumber} scan sees a full 2π per turn), but each ring's closing edge gets NO
 *       reciprocal contact — a shorted turn would kill the solenoid, so the ring stays electrically
 *       open at exactly one point while being geometrically whole.</li>
 *   <li><b>Leads outside the wrap.</b> Leads walk radially outward until they are provably beyond
 *       {@code MagneticAssembler}'s wrap-classification radius ({@code coreR + 4} voxels). That
 *       makes them "lead" cells, giving {@code detectWinding} exactly two boundary terminals — the
 *       old single-step leads were misclassified as wrap and the finished coil was electrically
 *       dead.</li>
 *   <li><b>Per-slice fit.</b> Ring centre and radius come from the iron cells of each ring's own
 *       axial slice (Chebyshev radius + 1), not from a global bounding-box guess — tight winding on
 *       any prism, no floating rings, no collisions with the core.</li>
 * </ol>
 *
 * The result is world-free geometry: placement checks, budget, and networking stay in the caller.
 */
public final class CoilWinder {

    private CoilWinder() {}

    /** One cell in the global 1/16-block lattice. */
    public record Cell(int x, int y, int z) {}

    /** One intentional, face-adjacent conductive segment between two path cells. */
    public record Link(Cell a, Cell b) {}

    /**
     * The planned coil as ONE ordered face-connected cell path ({@code leadA → rings → leadB}) plus
     * exactly the links that must become reciprocal contacts. Consecutive path pairs NOT covered by
     * a link are the deliberate ring-closure gaps (anti-shorted-turn). {@code wireCells()} counts
     * every voxel the plan will occupy.
     */
    public record Plan(List<Cell> path, Set<Link> links, Cell leadA, Cell leadB, int turns) {
        public int wireCells() { return path.size(); }
    }

    /** Axial pitch between successive turns, cells (≥2 so neighbouring rings can't touch). */
    private static final int PITCH = 2;

    /**
     * Plan a solenoid. Returns null (with no partial state) if the core is unsuitable or too short
     * for the requested turns — never silently reduces the count.
     */
    public static Plan plan(MagneticCore core, List<Cell> ironCells, int requestedTurns) {
        if (requestedTurns < 1 || ironCells.isEmpty()) return null;
        Axis axis = Axis.from(core);
        int lengthCells = Math.max(1, (int) Math.round(core.lengthM() / IronMaterial.VOXEL_SIZE));
        if (PITCH * (requestedTurns - 1) + 1 > lengthCells) return null;

        // Per-slice iron geometry: axial coordinate -> (bbox centre, Chebyshev half-extent).
        Map<Integer, Slice> slices = sliceIron(ironCells, axis);

        double wrapLimit = wrapRadiusVox(core);
        LinkedHashSet<Cell> path = new LinkedHashSet<>();
        Set<Link> links = new HashSet<>();
        Cell first = null, last = null;
        int midSlice = midAxial(slices);

        for (int t = 0; t < requestedTurns; t++) {
            int along = midSlice + (t - (requestedTurns - 1) / 2) * PITCH;
            Slice slice = nearestSlice(slices, along);
            if (slice == null) return null;

            // Tight fit: clear the widest extent of THIS slice plus one insulation cell.
            int radius = slice.halfExtent + 1;
            List<Cell> ring = ring(axis, slice.cu, slice.cv, along, radius);

            // Phase: rotate each ring so its ENTRY matches the previous ring's EXIT (u,v) — the
            // inter-turn bridge becomes one straight axial conductor.
            if (last != null) {
                int[] uv = perpendicularOf(last, axis, slice.cu(), slice.cv());
                ring = rotateToEntry(ring, axis, slice.cu(), slice.cv(), along, uv, radius);
            }
            // Serial bridge from the previous exit onto this ring's entry (straight axial step(s)).
            if (last != null && !bridge(path, links, axis, last, ring.get(0))) return null;

            path.addAll(ring);
            // Full-perimeter serial chain MINUS the closing edge (electrically open ring).
            linkPath(links, ring);
            if (first == null) first = ring.get(0);
            last = ring.get(ring.size() - 1);
        }
        if (first == null || last == null) return null;

        // Leads: radial escape beyond the wrap-classification radius, deterministic direction.
        List<Cell> tail = new ArrayList<>();
        Cell leadA = escapeWrap(tail, axis, first, slices, wrapLimit, path);
        attachLead(path, links, first, tail);
        Cell leadB;
        {
            List<Cell> tailB = new ArrayList<>();
            leadB = escapeWrap(tailB, axis, last, slices, wrapLimit, path);
            attachLead(path, links, last, tailB);
        }
        if (leadA == null || leadB == null || leadA.equals(leadB)) return null;
        return new Plan(List.copyOf(path), Set.copyOf(links), leadA, leadB, requestedTurns);
    }

    // ------------------------------------------------------------------
    // Core geometry helpers
    // ------------------------------------------------------------------

    private enum Axis {
        X, Y, Z;

        static Axis from(MagneticCore c) {
            if (Math.abs(c.axisDirX()) > 0.5) return X;
            if (Math.abs(c.axisDirY()) > 0.5) return Y;
            return Z;
        }
    }

    /** Iron footprint of one axial slice: perpendicular bbox centre and Chebyshev half-extent. */
    private record Slice(int cu, int cv, int halfExtent) {}

    private static Map<Integer, Slice> sliceIron(List<Cell> iron, Axis axis) {
        Map<Integer, Integer> minU = new HashMap<>(), maxU = new HashMap<>();
        Map<Integer, Integer> minV = new HashMap<>(), maxV = new HashMap<>();
        for (Cell c : iron) {
            int a = axisCoord(c, axis), u = perpU(c, axis), v = perpV(c, axis);
            minU.merge(a, u, Math::min); maxU.merge(a, u, Math::max);
            minV.merge(a, v, Math::min); maxV.merge(a, v, Math::max);
        }
        Map<Integer, Slice> out = new HashMap<>();
        for (Integer a : minU.keySet()) {
            int cu = (minU.get(a) + maxU.get(a)) / 2, cv = (minV.get(a) + maxV.get(a)) / 2;
            int ext = Math.max(maxU.get(a) - cu, cu - minU.get(a));
            ext = Math.max(ext, Math.max(maxV.get(a) - cv, cv - minV.get(a)));
            // NO forced minimum here: a 1×1 rod has ext = 0, and its tight winding is the 8-cell
            // octagon at Chebyshev radius 1 — every cell touching the core. Forcing ext ≥ 1 (the
            // old behaviour) pushed every ring one full pixel off the rod.
            out.put(a, new Slice(cu, cv, ext));
        }
        return out;
    }

    private static int midAxial(Map<Integer, Slice> slices) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (Integer a : slices.keySet()) { min = Math.min(min, a); max = Math.max(max, a); }
        return (min + max) / 2;
    }

    private static Slice nearestSlice(Map<Integer, Slice> slices, int along) {
        Slice best = null;
        int bestDist = Integer.MAX_VALUE;
        for (Map.Entry<Integer, Slice> e : slices.entrySet()) {
            int d = Math.abs(e.getKey() - along);
            if (d < bestDist) { bestDist = d; best = e.getValue(); }
        }
        return best;
    }

    /**
     * The wrap-classification radius used by {@code MagneticAssembler.coilRadiusVox}: the core's
     * cross-section equivalent radius plus 4 voxels of clearance. Leads must END beyond this.
     */
    private static double wrapRadiusVox(MagneticCore core) {
        double vox = IronMaterial.VOXEL_SIZE;
        double areaVox2 = core.crossSectionM2() / (vox * vox);
        return Math.sqrt(areaVox2 / Math.PI) + 4.0;
    }

    /**
     * PERPENDICULAR distance² from the slice axis — mirrors {@code MagneticAssembler#axisDistanceSq}
     * exactly (axial offset does not count), so "outside the wrap" means the same thing here.
     */
    private static double axisDistanceSq(Cell c, int cu, int cv, Axis axis) {
        double du = perpU(c, axis) - cu, dv = perpV(c, axis) - cv;
        return du * du + dv * dv;
    }

    // ------------------------------------------------------------------
    // Path construction
    // ------------------------------------------------------------------

    /** Full 8r-cell square perimeter, face-adjacent traversal, starting corner (-r, +r). */
    private static List<Cell> ring(Axis axis, int cu, int cv, int along, int r) {
        List<Cell> out = new ArrayList<>(8 * r);
        for (int u = -r; u <= r; u++) out.add(cell(axis, cu, cv, along, u, r));
        for (int v = r - 1; v >= -r; v--) out.add(cell(axis, cu, cv, along, r, v));
        for (int u = r - 1; u >= -r; u--) out.add(cell(axis, cu, cv, along, u, -r));
        for (int v = -r + 1; v < r; v++) out.add(cell(axis, cu, cv, along, -r, v));
        return out;
    }

    /** Rotate the cyclic perimeter so it starts at the cell whose (u,v) matches {@code target}. */
    private static List<Cell> rotateToEntry(List<Cell> ringIn, Axis axis, int cu, int cv,
                                            int along, int[] target, int r) {
        int n = ringIn.size();
        for (int i = 0; i < n; i++) {
            Cell c = ringIn.get(i);
            if (perpU(c, axis) == target[0] && perpV(c, axis) == target[1]) {
                List<Cell> out = new ArrayList<>(n);
                for (int k = 0; k < n; k++) out.add(ringIn.get((i + k) % n));
                return out;
            }
        }
        return ringIn; // shouldn't happen for a valid perimeter
    }

    /** Straight serial bridge: advance along the axis, then line up (u,v). False on collision. */
    private static boolean bridge(LinkedHashSet<Cell> path, Set<Link> links, Axis axis, Cell from, Cell to) {
        Cell c = from;
        while (axisCoord(c, axis) != axisCoord(to, axis)) {
            int step = Integer.signum(axisCoord(to, axis) - axisCoord(c, axis));
            Cell next = stepCell(c, axis, step);
            if (!path.add(next)) return false;
            links.add(new Link(c, next));
            c = next;
        }
        while (!c.equals(to)) {
            int du = Integer.signum(perpU(to, axis) - perpU(c, axis));
            int dv = Integer.signum(perpV(to, axis) - perpV(c, axis));
            Cell next = du != 0 ? stepU(c, axis, du) : stepV(c, axis, dv);
            if (!path.add(next)) return false;
            links.add(new Link(c, next));
            c = next;
        }
        return true;
    }

    /** Chain a lead (already produced as an ordered escape path) onto the winding at {@code at}. */
    private static void attachLead(LinkedHashSet<Cell> path, Set<Link> links, Cell at, List<Cell> lead) {
        Cell prev = at;
        for (Cell c : lead) {
            path.add(c);
            links.add(new Link(prev, c));
            prev = c;
        }
    }

    /**
     * Walk radially outward from {@code start} until the cell is safely OUTSIDE the assembler's
     * wrap radius, accumulating the escape path. The escape axis is the one with the LARGEST
     * absolute radial offset — every perimeter cell has {@code max(|du|,|dv|) = r}, so stepping
     * along that axis immediately leaves the ring band and can never cross the winding back (the
     * old fixed-axis escape walked straight through the ring from corner exits, shorting the coil).
     * Returns null instead of ever colliding with an existing path cell.
     */
    private static Cell escapeWrap(List<Cell> out, Axis axis, Cell start,
                                   Map<Integer, Slice> slices, double wrapLimit, Set<Cell> occupied) {
        Slice slice = nearestSlice(slices, axisCoord(start, axis));
        if (slice == null) return null;
        int du = perpU(start, axis) - slice.cu();
        int dv = perpV(start, axis) - slice.cv();
        boolean useU = Math.abs(du) > Math.abs(dv)
                || (Math.abs(du) == Math.abs(dv) && du != 0);
        int su = useU ? Integer.signum(du) : 0;
        int sv = useU ? 0 : Integer.signum(dv);
        if (su == 0 && sv == 0) su = 1;
        double limitSq = (wrapLimit + 0.5) * (wrapLimit + 0.5);

        Cell c = start;
        for (int guard = 0; guard < 64; guard++) {
            if (axisDistanceSq(c, slice.cu(), slice.cv(), axis) > limitSq) return c;
            Cell next = su != 0 ? stepU(c, axis, su) : stepV(c, axis, sv);
            if (occupied.contains(next)) return null; // never route a lead through the winding
            out.add(next);
            c = next;
        }
        return null; // ran away without escaping: degenerate core
    }

    /** Serial chain over an open path; the caller deliberately omits each ring's closing link. */
    private static void linkPath(Set<Link> links, List<Cell> path) {
        for (int i = 1; i < path.size(); i++) links.add(new Link(path.get(i - 1), path.get(i)));
    }

    // ------------------------------------------------------------------
    // Coordinate plumbing
    // ------------------------------------------------------------------

    private static int axisCoord(Cell c, Axis axis) {
        return switch (axis) { case X -> c.x(); case Y -> c.y(); case Z -> c.z(); };
    }

    private static int perpU(Cell c, Axis axis) {
        return switch (axis) { case X -> c.y(); case Y -> c.x(); case Z -> c.x(); };
    }

    private static int perpV(Cell c, Axis axis) {
        return switch (axis) { case X -> c.z(); case Y -> c.z(); case Z -> c.y(); };
    }

    /** Map (slice centre, along, u, v) back to a global cell. */
    private static Cell cell(Axis axis, int cu, int cv, int along, int u, int v) {
        return switch (axis) {
            case X -> new Cell(along, cu + u, cv + v);
            case Y -> new Cell(cu + u, along, cv + v);
            case Z -> new Cell(cu + u, cv + v, along);
        };
    }

    private static Cell stepCell(Cell c, Axis axis, int step) {
        return switch (axis) {
            case X -> new Cell(c.x() + step, c.y(), c.z());
            case Y -> new Cell(c.x(), c.y() + step, c.z());
            case Z -> new Cell(c.x(), c.y(), c.z() + step);
        };
    }

    private static Cell stepU(Cell c, Axis axis, int step) {
        return switch (axis) {
            case X -> new Cell(c.x(), c.y() + step, c.z());
            case Y -> new Cell(c.x() + step, c.y(), c.z());
            case Z -> new Cell(c.x() + step, c.y(), c.z());
        };
    }

    private static Cell stepV(Cell c, Axis axis, int step) {
        return switch (axis) {
            case X -> new Cell(c.x(), c.y(), c.z() + step);
            case Y -> new Cell(c.x(), c.y(), c.z() + step);
            case Z -> new Cell(c.x(), c.y() + step, c.z());
        };
    }

    private static int[] perpendicularOf(Cell c, Axis axis, int cu, int cv) {
        return new int[]{perpU(c, axis), perpV(c, axis)};
    }
}

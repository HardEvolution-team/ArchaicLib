package com.electrifiedded.archaiclib.haev.api.ree.wire;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Lays a free-angle wire between two points the way a real cable pulled taut lies: straight if
 * nothing is in the way, otherwise wrapped tight around the blocks between — over edges and around
 * corners, never through them. Pure: the world comes in as a {@link Solid} predicate.
 *
 * <ol>
 *   <li>Straight line clear → one span.</li>
 *   <li>Else A* over a {@value #STEP_DENOM}-per-block lattice of free points (26-neighbour, length
 *       cost) inside a box around the two ends.</li>
 *   <li>The lattice path is string-pulled (every waypoint that can be skipped with a clear chord is
 *       skipped), then each remaining corner is pulled in toward its neighbours' chord as far as it
 *       stays clear — the cable ends up a hair off the block edge it bends over.</li>
 * </ol>
 */
public final class SpanRouter {

    /** Whether a point is inside something a wire cannot pass through. */
    public interface Solid { boolean at(double x, double y, double z); }

    public static final int STEP_DENOM = 8;
    private static final double STEP = 1.0 / STEP_DENOM;
    /** Wire centre kept this far from any surface it wraps. */
    public static final double CLEARANCE = 0.03;
    /** Sampling step of a clearance check along a chord. */
    private static final double SAMPLE = 1.0 / 48;
    private static final int MAX_EXPANDED = 60_000;
    /** Margin of the search box around the two ends, blocks. */
    private static final int MARGIN = 3;

    private SpanRouter() {}

    /**
     * Route from {@code a} to {@code b}. The ends themselves may touch a surface (an anchor on a block
     * face). Returns the waypoints including both ends, or null if no route was found within the
     * search box / budget (the caller then lays the straight span or refuses).
     */
    public static List<double[]> route(double[] a, double[] b, Solid solid) {
        if (clear(a, b, solid, true, true)) return List.of(a.clone(), b.clone());
        // Lattice endpoints: the free lattice point nearest each end with a clear chord to it.
        long sa = attach(a, solid), sb = attach(b, solid);
        if (sa == Long.MIN_VALUE || sb == Long.MIN_VALUE) return null;
        int[] lo = new int[3], hi = new int[3];
        for (int i = 0; i < 3; i++) {
            lo[i] = (int) Math.floor((Math.min(a[i], b[i]) - MARGIN) * STEP_DENOM);
            hi[i] = (int) Math.ceil((Math.max(a[i], b[i]) + MARGIN) * STEP_DENOM);
        }
        List<double[]> lattice = astar(sa, sb, lo, hi, solid);
        if (lattice == null) return null;
        List<double[]> pts = new ArrayList<>(lattice.size() + 2);
        pts.add(a.clone());
        pts.addAll(lattice);
        pts.add(b.clone());
        List<double[]> pulled = stringPull(pts, solid);
        tighten(pulled, solid);
        return pulled;
    }

    /** Total length of a polyline. */
    public static double length(List<double[]> pts) {
        double l = 0;
        for (int i = 1; i < pts.size(); i++) l += dist(pts.get(i - 1), pts.get(i));
        return l;
    }

    // ------------------------------------------------------------------ geometry tests

    /** A point with its clearance ball free (centre + 6 axis probes). */
    static boolean free(double x, double y, double z, Solid s) {
        double c = CLEARANCE;
        return !s.at(x, y, z) && !s.at(x + c, y, z) && !s.at(x - c, y, z) && !s.at(x, y + c, z)
                && !s.at(x, y - c, z) && !s.at(x, y, z + c) && !s.at(x, y, z - c);
    }

    /**
     * Whether the chord p–q is clear. Near an end flagged {@code anchorP}/{@code anchorQ} (a point on a
     * surface) only the centre line must be outside solids for the first few centimetres.
     */
    static boolean clear(double[] p, double[] q, Solid s, boolean anchorP, boolean anchorQ) {
        double len = dist(p, q);
        int n = Math.max(1, (int) Math.ceil(len / SAMPLE));
        double soft = CLEARANCE * 2.5;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double x = p[0] + (q[0] - p[0]) * t, y = p[1] + (q[1] - p[1]) * t, z = p[2] + (q[2] - p[2]) * t;
            double fromP = t * len, fromQ = (1 - t) * len;
            boolean nearAnchor = (anchorP && fromP < soft) || (anchorQ && fromQ < soft);
            if (nearAnchor) {
                // The anchor sits on the face: let the wire leave it, but not run inside the block.
                if ((anchorP && fromP < 1e-3) || (anchorQ && fromQ < 1e-3)) continue;
                if (s.at(x, y, z)) return false;
            } else if (!free(x, y, z, s)) {
                return false;
            }
        }
        return true;
    }

    private static long attach(double[] p, Solid s) {
        int bx = (int) Math.round(p[0] * STEP_DENOM), by = (int) Math.round(p[1] * STEP_DENOM),
                bz = (int) Math.round(p[2] * STEP_DENOM);
        long best = Long.MIN_VALUE;
        double bestD = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) {
            int x = bx + dx, y = by + dy, z = bz + dz;
            double[] q = {x * STEP, y * STEP, z * STEP};
            double d = dist(p, q);
            if (d >= bestD || !free(q[0], q[1], q[2], s) || !clear(p, q, s, true, false)) continue;
            bestD = d;
            best = pack(x, y, z);
        }
        return best;
    }

    // ------------------------------------------------------------------ search

    private static List<double[]> astar(long start, long goal, int[] lo, int[] hi, Solid s) {
        Long2DoubleOpenHashMap g = new Long2DoubleOpenHashMap();
        g.defaultReturnValue(Double.MAX_VALUE);
        Long2LongOpenHashMap parent = new Long2LongOpenHashMap();
        LongOpenHashSet closed = new LongOpenHashSet();
        LongOpenHashSet blocked = new LongOpenHashSet(), freeSet = new LongOpenHashSet();
        int[] gl = unpack(goal);
        PriorityQueue<Open> open = new PriorityQueue<>();
        g.put(start, 0);
        open.add(new Open(h(unpack(start), gl), start));
        int expanded = 0;
        while (!open.isEmpty()) {
            long k = open.poll().key();
            if (!closed.add(k)) continue;
            if (k == goal) break;
            if (++expanded > MAX_EXPANDED) return null;
            int[] c = unpack(k);
            double gk = g.get(k);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                int x = c[0] + dx, y = c[1] + dy, z = c[2] + dz;
                if (x < lo[0] || y < lo[1] || z < lo[2] || x > hi[0] || y > hi[1] || z > hi[2]) continue;
                long nk = pack(x, y, z);
                if (closed.contains(nk) || blocked.contains(nk)) continue;
                if (!freeSet.contains(nk)) {
                    if (!free(x * STEP, y * STEP, z * STEP, s)) { blocked.add(nk); continue; }
                    freeSet.add(nk);
                }
                // A diagonal step must not cut through the corner it passes.
                if ((dx != 0 ? 1 : 0) + (dy != 0 ? 1 : 0) + (dz != 0 ? 1 : 0) > 1) {
                    double mx = (c[0] + 0.5 * dx) * STEP, my = (c[1] + 0.5 * dy) * STEP, mz = (c[2] + 0.5 * dz) * STEP;
                    if (!free(mx, my, mz, s)) continue;
                }
                double ng = gk + Math.sqrt(dx * dx + dy * dy + dz * dz) * STEP;
                if (ng < g.get(nk)) {
                    g.put(nk, ng);
                    parent.put(nk, k);
                    open.add(new Open(ng + h(new int[]{x, y, z}, gl), nk));
                }
            }
        }
        if (!closed.contains(goal)) return null;
        List<double[]> out = new ArrayList<>();
        for (long k = goal; ; k = parent.get(k)) {
            int[] c = unpack(k);
            out.add(0, new double[]{c[0] * STEP, c[1] * STEP, c[2] * STEP});
            if (k == start) break;
        }
        return out;
    }

    private record Open(double f, long key) implements Comparable<Open> {
        @Override public int compareTo(Open o) { return Double.compare(f, o.f); }
    }

    private static double h(int[] a, int[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz) * STEP;
    }

    // ------------------------------------------------------------------ smoothing

    /** Greedy line-of-sight shortcutting from each kept point to the farthest visible one. */
    private static List<double[]> stringPull(List<double[]> pts, Solid s) {
        List<double[]> out = new ArrayList<>();
        int last = pts.size() - 1;
        int i = 0;
        out.add(pts.get(0));
        while (i < last) {
            int j = last;
            while (j > i + 1 && !clear(pts.get(i), pts.get(j), s, i == 0, j == last)) j--;
            out.add(pts.get(j));
            i = j;
        }
        return out;
    }

    /**
     * Pull every interior corner toward the chord of its neighbours (bisection on the blend factor)
     * while both adjacent chords stay clear — the bend settles against the edge it wraps.
     */
    private static void tighten(List<double[]> pts, Solid s) {
        int last = pts.size() - 1;
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 1; i < last; i++) {
                double[] p = pts.get(i - 1), c = pts.get(i), n = pts.get(i + 1);
                // The point on the neighbours' chord closest to c.
                double[] d = {n[0] - p[0], n[1] - p[1], n[2] - p[2]};
                double dd = d[0] * d[0] + d[1] * d[1] + d[2] * d[2];
                double t = dd < 1e-12 ? 0 : Math.max(0, Math.min(1,
                        ((c[0] - p[0]) * d[0] + (c[1] - p[1]) * d[1] + (c[2] - p[2]) * d[2]) / dd));
                double[] target = {p[0] + d[0] * t, p[1] + d[1] * t, p[2] + d[2] * t};
                double good = 0, bad = 1;
                for (int it = 0; it < 10; it++) {
                    double m = 0.5 * (good + bad);
                    double[] q = lerp(c, target, m);
                    if (free(q[0], q[1], q[2], s) && clear(p, q, s, i - 1 == 0, false) && clear(q, n, s, false, i + 1 == last)) good = m;
                    else bad = m;
                }
                if (good > 0) pts.set(i, lerp(c, target, good));
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private static double[] lerp(double[] a, double[] b, double t) {
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    private static double dist(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    private static int[] unpack(long k) {
        int x = (int) (k >> 42) & 0x1FFFFF, y = (int) (k >> 21) & 0x1FFFFF, z = (int) k & 0x1FFFFF;
        return new int[]{(x << 11) >> 11, (y << 11) >> 11, (z << 11) >> 11};
    }
}

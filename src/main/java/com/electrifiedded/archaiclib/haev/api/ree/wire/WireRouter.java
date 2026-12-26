package com.electrifiedded.archaiclib.haev.api.ree.wire;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Finds a non-crossing voxel path between two points in the world's global 1-pixel grid — the brain
 * behind the auto-routing wire tool. Given a start and end voxel (global coordinates, i.e.
 * {@code blockPos*16 + localCell}), it runs <b>A*</b> over the 6-connected voxel lattice using the
 * Manhattan distance as heuristic, treating an occupied cell or an impassable block as a wall. Adjacent
 * cells remain usable: thin insulated strands only connect through their explicit face contacts, so
 * independent traces may run directly side by side without merging. A* heads straight for the goal
 * instead of expanding a uniform ball, so there is no radius limit — a straight run of any length is
 * found in time proportional to its length, not its bounding volume.
 *
 * <p>Pure and World-free: the caller supplies a {@link Grid} deciding which cells are free, so this
 * is unit-testable with a plain in-memory grid. A {@code maxExpansions} guard bounds the worst case
 * (a route that has to snake around a big obstacle) so a hopeless search fails instead of hanging.
 */
public final class WireRouter {

    /** Whether a global voxel cell may be used by the route (empty and clear of foreign wire). */
    @FunctionalInterface
    public interface Grid {
        boolean isFree(int gx, int gy, int gz);

        /**
         * Cost of stepping into a free cell (1 = one pixel of wire). A grid that makes cells lying
         * against a surface cheaper gets cable that runs along walls and floors instead of across
         * open space.
         */
        default double stepCost(int gx, int gy, int gz) { return 1; }

        /** Lower bound of {@link #stepCost} (keeps the A* heuristic admissible). */
        default double minStepCost() { return 1; }
    }

    private WireRouter() {}

    private static final int[][] STEPS = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};

    /**
     * Shortest 6-connected path of free cells from {@code a} to {@code b} inclusive, or an empty list
     * if none is found within {@code maxExpansions} node pops. The endpoints are always walkable even
     * if {@link Grid#isFree} reports them occupied (they're the terminals being joined).
     *
     * <p>Among equal-length routes the search prefers STRAIGHT runs: continuing in the current
     * direction costs an epsilon less than turning, so laid wire reads as clean L-shaped runs
     * instead of random staircases. The epsilon is far below one step, so path LENGTH is unaffected.
     *
     * @param a             start global voxel {@code [gx,gy,gz]}
     * @param b             end global voxel
     * @param grid          freeness test for intermediate cells
     * @param maxExpansions cap on nodes expanded — the only bound; there is no spatial radius limit
     */
    public static List<int[]> route(int[] a, int[] b, Grid grid, int maxExpansions) {
        long start = key(a[0], a[1], a[2]);
        long goal = key(b[0], b[1], b[2]);
        if (start == goal) return List.of(a.clone());

        // Tie-break: a turn costs this much extra "length", biasing toward straight runs.
        final double TURN_EPSILON = 1e-3;
        final double hScale = Math.max(0.05, Math.min(1, grid.minStepCost()));

        it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap cameFrom = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
        it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap gScore = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
        gScore.defaultReturnValue(Double.MAX_VALUE);
        it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap dirOf = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        dirOf.defaultReturnValue(-1);
        it.unimi.dsi.fastutil.longs.LongOpenHashSet closed = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        PriorityQueue<Open> open = new PriorityQueue<>();
        gScore.put(start, 0);
        open.add(new Open(start, hScale * manhattan(a, b)));

        int expansions = 0;
        while (!open.isEmpty()) {
            long cur = open.poll().key();
            if (!closed.add(cur)) continue;
            if (cur == goal) return reconstruct(cameFrom, start, cur);
            if (++expansions > maxExpansions) return List.of();

            int cx = ux(cur), cy = uy(cur), cz = uz(cur);
            double cg = gScore.get(cur);
            int curDir = dirOf.get(cur);
            for (int d = 0; d < STEPS.length; d++) {
                int[] st = STEPS[d];
                int nx = cx + st[0], ny = cy + st[1], nz = cz + st[2];
                long nk = key(nx, ny, nz);
                if (closed.contains(nk)) continue;
                boolean isGoal = nk == goal;
                if (!isGoal && !grid.isFree(nx, ny, nz)) continue;
                double step = isGoal ? hScale : grid.stepCost(nx, ny, nz);
                double tentative = cg + step + (curDir >= 0 && curDir != d ? TURN_EPSILON : 0);
                if (tentative >= gScore.get(nk)) continue;
                cameFrom.put(nk, cur);
                gScore.put(nk, tentative);
                dirOf.put(nk, d);
                open.add(new Open(nk, tentative + hScale * manhattan(nx, ny, nz, b[0], b[1], b[2])));
            }
        }
        return List.of();
    }

    private record Open(long key, double f) implements Comparable<Open> {
        @Override public int compareTo(Open o) { return Double.compare(f, o.f); }
    }

    private static List<int[]> reconstruct(it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap cameFrom, long start, long goal) {
        List<int[]> path = new ArrayList<>();
        long cur = goal;
        while (true) {
            path.add(new int[]{ux(cur), uy(cur), uz(cur)});
            if (cur == start) break;
            cur = cameFrom.get(cur);
        }
        Collections.reverse(path);
        return path;
    }

    // 21-bit signed packing per axis into a long (range ±1,048,575 voxels ≈ ±65k blocks — plenty).
    private static final int BITS = 21;
    private static final long MASK = (1L << BITS) - 1;
    private static final int BIAS = 1 << (BITS - 1);

    private static long key(int x, int y, int z) {
        return (((long) (x + BIAS) & MASK) << (2 * BITS))
             | (((long) (y + BIAS) & MASK) << BITS)
             |  ((long) (z + BIAS) & MASK);
    }
    private static int ux(long k) { return (int) ((k >> (2 * BITS)) & MASK) - BIAS; }
    private static int uy(long k) { return (int) ((k >> BITS) & MASK) - BIAS; }
    private static int uz(long k) { return (int) (k & MASK) - BIAS; }

    private static int manhattan(int[] a, int[] b) {
        return manhattan(a[0], a[1], a[2], b[0], b[1], b[2]);
    }
    private static int manhattan(int ax, int ay, int az, int bx, int by, int bz) {
        return Math.abs(ax - bx) + Math.abs(ay - by) + Math.abs(az - bz);
    }
}

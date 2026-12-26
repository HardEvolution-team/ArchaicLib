package com.electrifiedded.archaiclib.haev.api.explosion.solver;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.stream.IntStream;

/**
 * Shock-wave propagation over a coarse resistance grid, solved as a label-correcting shortest-path problem in parallel tiles.
 *
 * <p>Each cell's value is the effective path cost from the charge: geometric step length (26-neighbourhood) plus a penalty for
 * leaving a cell that the wave failed to break. Impassable cells (bedrock, barrier) are walls the wave has to go around, so the
 * cost behind a wall is the length of the detour and the pressure there is lower (a diffraction shadow). A cell that breaks
 * lets the wave through almost freely, which makes a crater grow into the ground from the surface while the air above carries
 * the front outwards.
 *
 * <p>Parallel scheme: the grid is split into {@value #TILE}³ tiles. A round runs a local Dijkstra in every active tile at once
 * (each tile writes only its own cells, reads its neighbours' current costs), and a tile whose border improved activates its
 * neighbours for the next round. Costs only decrease and the out-penalty is monotone in the cost, so the rounds converge to the
 * same result as a global Dijkstra. Stale reads across tile borders within a round only cost an extra round.
 */
public final class ShockwaveSolver {

    public static final int TILE = 16;
    /** Resistance at or above which a cell is a wall (vanilla bedrock reports 3.6M / 5). */
    public static final float WALL = 600_000f;

    private static final int[] DX = new int[26], DY = new int[26], DZ = new int[26];
    private static final float[] LEN = new float[26];

    static {
        int n = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dy == 0 && dz == 0) continue;
            DX[n] = dx; DY[n] = dy; DZ[n] = dz;
            LEN[n] = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            n++;
        }
    }

    private final int nx, ny, nz, tx, ty, tz;
    private final float[] resist;
    private final float[] cost;
    private final int[] offsets = new int[26];
    private final PressureModel model;

    /**
     * @param resist per-cell average explosion resistance (x fastest, then z, then y: {@code i = x + nx * (z + nz * y)});
     *               {@code >= WALL} is impassable
     */
    public ShockwaveSolver(int nx, int ny, int nz, float[] resist, PressureModel model) {
        if (resist.length != nx * ny * nz) throw new IllegalArgumentException("resist size");
        this.nx = nx; this.ny = ny; this.nz = nz;
        this.tx = (nx + TILE - 1) / TILE; this.ty = (ny + TILE - 1) / TILE; this.tz = (nz + TILE - 1) / TILE;
        this.resist = resist;
        for (int k = 0; k < 26; k++) offsets[k] = index(DX[k], DY[k], DZ[k]);
        this.model = model;
        this.cost = new float[nx * ny * nz];
        Arrays.fill(cost, Float.POSITIVE_INFINITY);
    }

    public int index(int x, int y, int z) { return x + nx * (z + nz * y); }

    /** Solve from the charge cell. Returns the number of rounds (for diagnostics). */
    public int solve(int sx, int sy, int sz, ForkJoinPool pool) {
        int src = index(sx, sy, sz);
        cost[src] = 0f;
        int tileCount = tx * ty * tz;
        AtomicIntegerArray next = new AtomicIntegerArray(tileCount);
        int[] active = new int[tileCount];
        active[0] = tileOf(sx, sy, sz);
        int count = 1;
        int rounds = 0;
        while (count != 0) {
            int seed = rounds++ == 0 ? src : -1;
            int limit = count;
            if (limit == 1) runTile(active[0], next, seed);
            else pool.submit(() -> IntStream.range(0, limit).parallel().forEach(i -> runTile(active[i], next, seed))).join();
            count = 0;
            for (int t = 0; t < tileCount; t++) if (next.get(t) != 0) {
                next.set(t, 0);
                active[count++] = t;
            }
        }
        return rounds;
    }

    private int tileOf(int x, int y, int z) { return x / TILE + tx * (z / TILE + tz * (y / TILE)); }

    private void runTile(int t, AtomicIntegerArray next, int seed) {
        int bx = (t % tx) * TILE, bz = ((t / tx) % tz) * TILE, by = (t / (tx * tz)) * TILE;
        int ex = Math.min(bx + TILE, nx), ey = Math.min(by + TILE, ny), ez = Math.min(bz + TILE, nz);
        int w = ex - bx, d = ez - bz, h = ey - by;
        Heap heap = Heap.LOCAL.get();
        heap.reset(w * d * h);
        // Previous runs drained the heap: only the source and improved boundary labels need propagation.
        if (seed >= 0 && resist[seed] < WALL) heap.push(seed, 0f);
        for (int y = by; y < ey; y++) for (int z = bz; z < ez; z++) for (int x = bx; x < ex; x++) {
            if (x != bx && x != ex - 1 && y != by && y != ey - 1 && z != bz && z != ez - 1) continue;
            int i = index(x, y, z);
            if (resist[i] >= WALL) continue;
            float best = cost[i];
            {
                for (int k = 0; k < 26; k++) {
                    int qx = x + DX[k], qy = y + DY[k], qz = z + DZ[k];
                    if (qx < 0 || qy < 0 || qz < 0 || qx >= nx || qy >= ny || qz >= nz) continue;
                    if (qx >= bx && qx < ex && qy >= by && qy < ey && qz >= bz && qz < ez) continue;
                    int j = i + offsets[k];
                    float c = cost[j];
                    if (c == Float.POSITIVE_INFINITY || resist[j] >= WALL) continue;
                    float nc = c + LEN[k] + model.exitPenalty(c, resist[j]);
                    if (nc < best) best = nc;
                }
            }
            if (best < cost[i]) {
                cost[i] = best;
                heap.push(i, best);
            }
        }
        boolean[] borderChanged = new boolean[27];
        float reach = model.reach();
        while (heap.size() > 0) {
            float c = heap.topKey();
            int i = heap.pop();
            if (c > cost[i]) continue;
            int x = i % nx, z = (i / nx) % nz, y = i / (nx * nz);
            float exit = model.exitPenalty(c, resist[i]);
            if (x > bx && x < ex - 1 && y > by && y < ey - 1 && z > bz && z < ez - 1) {
                // Every neighbour belongs to this tile; no coordinate or ownership checks.
                for (int k = 0; k < 26; k++) {
                    int j = i + offsets[k];
                    float nc = c + LEN[k] + exit;
                    if (nc < reach && nc < cost[j] && resist[j] < WALL) {
                        cost[j] = nc;
                        heap.push(j, nc);
                    }
                }
                continue;
            }
            for (int k = 0; k < 26; k++) {
                int qx = x + DX[k], qy = y + DY[k], qz = z + DZ[k];
                if (qx < 0 || qy < 0 || qz < 0 || qx >= nx || qy >= ny || qz >= nz) continue;
                int j = index(qx, qy, qz);
                if (resist[j] >= WALL) continue;
                float nc = c + LEN[k] + exit;
                if (nc >= reach) continue;
                if (qx >= bx && qx < ex && qy >= by && qy < ey && qz >= bz && qz < ez) {
                    if (nc < cost[j]) { cost[j] = nc; heap.push(j, nc); }
                } else if (nc < cost[j]) {
                    // Outside: the neighbour tile picks this up in its seed pass next round.
                    int ox = qx < bx ? 0 : qx >= ex ? 2 : 1, oy = qy < by ? 0 : qy >= ey ? 2 : 1, oz = qz < bz ? 0 : qz >= ez ? 2 : 1;
                    borderChanged[ox + 3 * (oz + 3 * oy)] = true;
                }
            }
        }
        int ttx = t % tx, ttz = (t / tx) % tz, tty = t / (tx * tz);
        for (int s = 0; s < 27; s++) {
            if (!borderChanged[s]) continue;
            int ax = ttx + s % 3 - 1, az = ttz + (s / 3) % 3 - 1, ay = tty + s / 9 - 1;
            if (ax < 0 || ay < 0 || az < 0 || ax >= tx || ay >= ty || az >= tz) continue;
            next.set(ax + tx * (az + tz * ay), 1);
        }
    }

    public float cost(int i) { return cost[i]; }

    public float[] costs() { return cost; }

    /** Pressure at a cell (0 when unreached). */
    public float pressure(int i) { float c = cost[i]; return c == Float.POSITIVE_INFINITY ? 0f : model.pressure(c); }

    public int nx() { return nx; }
    public int ny() { return ny; }
    public int nz() { return nz; }

    /** Indexed binary min-heap over primitive keys, reused per worker thread. */
    private static final class Heap {
        static final ThreadLocal<Heap> LOCAL = ThreadLocal.withInitial(Heap::new);
        int[] ids = new int[4096];
        float[] keys = new float[4096];
        int n;

        void reset(int cap) {
            n = 0;
            if (ids.length < cap * 4) { ids = new int[cap * 4]; keys = new float[cap * 4]; }
        }

        int size() { return n; }

        float topKey() { return keys[0]; }

        void push(int id, float key) {
            if (n == ids.length) { ids = Arrays.copyOf(ids, n * 2); keys = Arrays.copyOf(keys, n * 2); }
            int i = n++;
            while (i > 0) {
                int p = (i - 1) >>> 1;
                if (keys[p] <= key) break;
                ids[i] = ids[p]; keys[i] = keys[p]; i = p;
            }
            ids[i] = id; keys[i] = key;
        }

        int pop() {
            int top = ids[0];
            int lastId = ids[--n];
            float lastKey = keys[n];
            int i = 0;
            while (true) {
                int l = 2 * i + 1;
                if (l >= n) break;
                int r = l + 1;
                int m = r < n && keys[r] < keys[l] ? r : l;
                if (keys[m] >= lastKey) break;
                ids[i] = ids[m]; keys[i] = keys[m]; i = m;
            }
            ids[i] = lastId; keys[i] = lastKey;
            return top;
        }
    }
}

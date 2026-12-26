package com.electrifiedded.archaiclib.modern.crawl;

import com.electrifiedded.archaiclib.modern.world.VoxelQuery;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pathfinding over surfaces: A* through the free cells that touch something solid, so a path may run up a wall or a
 * tree trunk, along a ceiling, over an edge and through a one block hole. Diagonal moves cut over single steps.
 * Every point of the result carries the direction the creature's back faces there. Steps of up to {@link #stepRun}
 * cells are walked upright, longer rises are climbed.
 */
public final class CrawlNav {
    public interface CellCost { double extra(int x, int y, int z, boolean floor); }

    public static final class Node {
        public final int x, y, z;
        public final Vector3d pos = new Vector3d(), up = new Vector3d(0, 1, 0);
        public boolean floor, water, door;
        Node(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    }

    private static final int[][] FACE = {{0, -1, 0}, {0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int OPEN = 64, WATER = 128;
    private static final int[][] STEPS;

    static {
        List<int[]> l = new ArrayList<>();
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            int n = Math.abs(x) + Math.abs(y) + Math.abs(z);
            if (n == 1 || n == 2) l.add(new int[]{x, y, z});
        }
        STEPS = l.toArray(new int[0][]);
    }

    private final VoxelQuery q;
    /** how far the middle of the body keeps from the surface */
    public double hover = 0.45;
    public int maxNodes = 3000, stepRun = 1;
    public double wallCost = 1.35, ceilingCost = 1.6, floorCost = 1, waterCost = 2.4;
    public boolean canClimb = true, openDoors = true;
    public CellCost extra;
    /** a tall creature: cells of free height it likes to have over the floor, and the cost of each one missing */
    public int tall = 1;
    public double lowCost, sideCost;
    /** the last path ends at the goal and not just near it */
    public boolean reached;
    public int visited;

    private final Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap();
    private final Long2IntOpenHashMap index = new Long2IntOpenHashMap();
    private final Long2ByteOpenHashMap tight = new Long2ByteOpenHashMap();
    private long[] key = new long[512];
    private int[] from = new int[512], heap = new int[512];
    private double[] cost = new double[512], score = new double[512];
    private boolean[] closed = new boolean[512];
    private int count, heapSize;

    public CrawlNav(VoxelQuery q) { this.q = q; index.defaultReturnValue(-1); }

    private static long pack(int x, int y, int z) { return new BlockPos(x, y, z).toLong(); }

    /** the core of the body fits into the middle of this cell */
    public boolean open(int x, int y, int z) {
        if (y < 1 || y > 254) return false;
        if (q.solid(x, y, z)) {
            if (openDoors && woodenDoor(q.state(x, y, z))) return true;
            if (blocksCore(x, y, z, y + 0.5)) return false;
        }
        IBlockState low = q.state(x, y - 1, z); // fences and walls stick out into the cell above
        return low.getMaterial() == Material.AIR || q.fullCube(x, y - 1, z) || !q.solid(x, y - 1, z) || !blocksCore(x, y - 1, z, y + 0.5);
    }

    private boolean blocksCore(int x, int y, int z, double cy) {
        if (q.fullCube(x, y, z)) return true;
        double cx = x + 0.5, cz = z + 0.5;
        for (AxisAlignedBB b : q.boxes(x, y, z)) {
            double dx = cx - VoxelQuery.clamp(cx, b.minX, b.maxX), dy = cy - VoxelQuery.clamp(cy, b.minY, b.maxY), dz = cz - VoxelQuery.clamp(cz, b.minZ, b.maxZ);
            if (dx * dx + dy * dy + dz * dz < 0.27 * 0.27) return true;
        }
        return false;
    }

    static boolean woodenDoor(IBlockState s) { return s.getBlock() instanceof BlockDoor && s.getMaterial() == Material.WOOD; }

    /** bits 0-5: solid neighbours, OPEN: can be entered (and has something to hold on to), WATER */
    private int cell(int x, int y, int z) {
        long k = pack(x, y, z);
        if (cells.containsKey(k)) return cells.get(k) & 255;
        int c = 0;
        if (open(x, y, z)) {
            IBlockState s = q.state(x, y, z);
            if (s.getMaterial() == Material.WATER) c = OPEN | WATER;
            else if (s.getMaterial() != Material.LAVA && s.getMaterial() != Material.FIRE) {
                for (int f = 0; f < 6; f++) if (holds(x + FACE[f][0], y + FACE[f][1], z + FACE[f][2])) c |= 1 << f;
                if (c != 0) c |= OPEN;
                else if (canClimb) {
                    for (int[] d : STEPS) {
                        if (Math.abs(d[0]) + Math.abs(d[1]) + Math.abs(d[2]) != 2) continue;
                        if (holds(x + d[0], y + d[1], z + d[2])) { c = OPEN; break; }
                    }
                }
                if (!canClimb && (c & 1) == 0) c = 0;
            }
        }
        cells.put(k, (byte) c);
        return c;
    }

    private boolean holds(int x, int y, int z) { return y >= 0 && q.solid(x, y, z) && !woodenDoor(q.state(x, y, z)); }

    private boolean free(int x, int y, int z) { return (cell(x, y, z) & OPEN) != 0 || open(x, y, z); }

    /** cells of headroom short of {@link #tall} */
    private int missing(int x, int y, int z) {
        long k = pack(x, y, z);
        if (tight.containsKey(k)) return tight.get(k);
        int m = 0;
        for (int i = 1; i < tall; i++) if (q.solid(x, y + i, z)) { m = tall - i; break; }
        tight.put(k, (byte) m);
        return m;
    }

    /** nearest cell that can be stood in around a point */
    public BlockPos snap(Vector3d p, int r) {
        int bx = VoxelQuery.fl(p.x), by = VoxelQuery.fl(p.y), bz = VoxelQuery.fl(p.z);
        BlockPos best = null;
        double bd = 1e9;
        for (int y = by - r; y <= by + r; y++) for (int x = bx - r; x <= bx + r; x++) for (int z = bz - r; z <= bz + r; z++) {
            int c = cell(x, y, z);
            if ((c & OPEN) == 0) continue;
            double d = p.distanceSquared(x + 0.5, y + 0.5, z + 0.5) + ((c & 1) == 0 ? 0.3 : 0);
            if (d < bd) { bd = d; best = new BlockPos(x, y, z); }
        }
        return best;
    }

    /** null when there is nowhere to go; otherwise at least the start cell */
    public List<Node> find(Vector3d start, Vector3d goal, double arrive) {
        cells.clear(); index.clear(); tight.clear();
        count = heapSize = 0;
        reached = false;
        BlockPos s = snap(start, 1), g = snap(goal, 2);
        if (s == null) return null;
        double gx = goal.x, gy = goal.y, gz = goal.z;
        if (g != null) { gx = g.getX() + 0.5; gy = g.getY() + 0.5; gz = g.getZ() + 0.5; }
        add(s.toLong(), -1, 0, dist(s.getX(), s.getY(), s.getZ(), gx, gy, gz));
        int best = 0;
        double bestD = 1e18;
        visited = 0;
        while (heapSize > 0 && visited < maxNodes) {
            int n = pop();
            if (closed[n]) continue;
            closed[n] = true;
            visited++;
            BlockPos p = BlockPos.fromLong(key[n]);
            int x = p.getX(), y = p.getY(), z = p.getZ();
            double d = dist(x, y, z, gx, gy, gz);
            if (d < bestD) { bestD = d; best = n; }
            if (d <= arrive || d < 0.1) { reached = true; best = n; break; }
            for (int[] st : STEPS) {
                int nx = x + st[0], ny = y + st[1], nz = z + st[2];
                int c = cell(nx, ny, nz);
                if ((c & OPEN) == 0) continue;
                double len = 1;
                if (Math.abs(st[0]) + Math.abs(st[1]) + Math.abs(st[2]) == 2) {
                    len = 1.414;
                    // both corners free: flat diagonal. One free corner is enough to slip over an edge.
                    boolean a = st[0] == 0 ? free(x, ny, z) : free(nx, y, z);
                    boolean b = st[0] == 0 ? free(x, y, nz) : st[1] == 0 ? free(x, y, nz) : free(x, ny, z);
                    if (st[1] == 0 ? !(a && b) : !(a || b)) continue;
                }
                double k = (c & WATER) != 0 ? waterCost : (c & 1) != 0 ? floorCost : (c & 0b111100) != 0 ? wallCost : (c & 2) != 0 ? ceilingCost : wallCost + 0.15;
                double nc = cost[n] + len * k + (extra == null ? 0 : extra.extra(nx, ny, nz, (c & 1) != 0));
                if ((c & 1) != 0 && (lowCost > 0 || sideCost > 0)) nc += lowCost * missing(nx, ny, nz) + ((c & 0b111100) != 0 ? sideCost : 0);
                long nk = pack(nx, ny, nz);
                int i = index.get(nk);
                if (i < 0) add(nk, n, nc, nc + dist(nx, ny, nz, gx, gy, gz));
                else if (!closed[i] && nc < cost[i] - 1e-6) {
                    cost[i] = nc; from[i] = n; score[i] = nc + dist(nx, ny, nz, gx, gy, gz);
                    push(i);
                }
            }
        }
        List<Node> path = new ArrayList<>();
        for (int i = best; i >= 0; i = from[i]) {
            BlockPos p = BlockPos.fromLong(key[i]);
            Node o = new Node(p.getX(), p.getY(), p.getZ());
            int c = cell(o.x, o.y, o.z);
            o.floor = (c & 1) != 0; o.water = (c & WATER) != 0;
            o.door = woodenDoor(q.state(o.x, o.y, o.z));
            path.add(0, o);
        }
        orient(path);
        return path;
    }

    private static double dist(int x, int y, int z, double gx, double gy, double gz) {
        double a = x + 0.5 - gx, b = y + 0.5 - gy, c = z + 0.5 - gz;
        return Math.sqrt(a * a + b * b + c * c);
    }

    private void orient(List<Node> path) {
        int n = path.size();
        for (int i = 0; i < n; i++) {
            if (path.get(i).floor || path.get(i).water) continue;
            int j = i;
            while (j + 1 < n && !path.get(j + 1).floor && !path.get(j + 1).water) j++;
            boolean step = j - i + 1 <= stepRun && i > 0 && j + 1 < n;
            if (!step) {
                int face = -1;
                for (int k = i; k <= j; k++) {
                    Node o = path.get(k);
                    int c = cell(o.x, o.y, o.z) & 63;
                    if (c == 0) { // over an edge: lean on whatever is diagonal
                        o.up.zero();
                        for (int[] d : STEPS) if (holds(o.x + d[0], o.y + d[1], o.z + d[2])) o.up.sub(d[0], d[1], d[2]);
                        if (o.up.lengthSquared() < 1e-6) o.up.set(0, 1, 0);
                        o.up.normalize();
                        face = -1;
                        continue;
                    }
                    if (face < 0 || (c & 1 << face) == 0) { // hold on to the face that lasts longest
                        int longest = -1;
                        for (int f = 1; f < 6; f++) {
                            int run = 0;
                            for (int m = k; m <= j; m++) { Node r = path.get(m); if ((cell(r.x, r.y, r.z) & 1 << f) == 0) break; run++; }
                            if (run > longest) { longest = run; face = f; }
                        }
                    }
                    o.up.set(-FACE[face][0], -FACE[face][1], -FACE[face][2]);
                }
            }
            i = j;
        }
        for (Node o : path) o.pos.set(rest(new Vector3d(o.x + 0.5, o.y + 0.5, o.z + 0.5), o.up));
    }

    /** the point {@link #hover} above the surface under a cell */
    public Vector3d rest(Vector3d c, Vector3d up) {
        VoxelQuery.Hit h = q.raycast(c, new Vector3d(up).negate(), 1.1);
        return h == null ? c : new Vector3d(h.point).fma(hover, up);
    }

    // ------------------------------------------------------------------ open list

    private void add(long k, int parent, double c, double s) {
        if (count == key.length) {
            int n = count * 2;
            key = Arrays.copyOf(key, n); from = Arrays.copyOf(from, n); cost = Arrays.copyOf(cost, n);
            score = Arrays.copyOf(score, n); closed = Arrays.copyOf(closed, n);
        }
        key[count] = k; from[count] = parent; cost[count] = c; score[count] = s; closed[count] = false;
        index.put(k, count);
        push(count++);
    }

    private void push(int n) {
        if (heapSize == heap.length) heap = Arrays.copyOf(heap, heapSize * 2);
        int i = heapSize++;
        heap[i] = n;
        while (i > 0) {
            int p = i - 1 >> 1;
            if (score[heap[p]] <= score[heap[i]]) break;
            int t = heap[p]; heap[p] = heap[i]; heap[i] = t;
            i = p;
        }
    }

    private int pop() {
        int top = heap[0];
        heap[0] = heap[--heapSize];
        for (int i = 0; ; ) {
            int l = i * 2 + 1, m = i;
            if (l < heapSize && score[heap[l]] < score[heap[m]]) m = l;
            if (l + 1 < heapSize && score[heap[l + 1]] < score[heap[m]]) m = l + 1;
            if (m == i) break;
            int t = heap[m]; heap[m] = heap[i]; heap[i] = t;
            i = m;
        }
        return top;
    }
}

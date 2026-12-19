package com.electrifiedded.archaiclib.modern.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.joml.Vector3d;

/**
 * Block-exact collision queries for procedurally moving creatures that do their own physics
 * (wall/ceiling crawlers, IK walkers): solid/full-cube tests, collision boxes, a DDA voxel raycast that
 * respects partial shapes (slabs, stairs, fences) and a nearest-surface probe with a blended normal.
 * Unloaded chunks read as solid stone so a probe never forces chunk loading or generation.
 * JOML vectors (bundled by Cleanroom) so 1.17+ code using them ports unchanged.
 */
public class VoxelQuery {
    protected final World world;
    protected final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
    private static final AxisAlignedBB HUGE = new AxisAlignedBB(-3.0E7, -64, -3.0E7, 3.0E7, 512, 3.0E7);
    private static final List<AxisAlignedBB> UNIT = Collections.singletonList(Block.FULL_BLOCK_AABB);

    public VoxelQuery(World world) { this.world = world; }

    public World world() { return world; }

    /** Block state, bedrock below 0, air above 255, stone where the chunk is not loaded. */
    public IBlockState state(int x, int y, int z) {
        if (y < 0) return Blocks.BEDROCK.getDefaultState();
        if (y > 255) return Blocks.AIR.getDefaultState();
        mp.setPos(x, y, z);
        if (!world.isBlockLoaded(mp, false)) return Blocks.STONE.getDefaultState();
        return world.getBlockState(mp);
    }

    public boolean solid(int x, int y, int z) {
        IBlockState s = state(x, y, z);
        if (s.getMaterial() == Material.AIR) return false;
        return s.getCollisionBoundingBox(world, mp.setPos(x, y, z)) != Block.NULL_AABB;
    }

    /** Water, lava or fire: places a crawler should not stand in. */
    public boolean water(int x, int y, int z) {
        if (y < 0 || y > 255) return false;
        IBlockState s = state(x, y, z);
        return s.getMaterial().isLiquid() || s.getBlock() == Blocks.FIRE;
    }

    public boolean waterAt(Vector3d p) { return water(fl(p.x), fl(p.y), fl(p.z)); }

    public boolean fullCube(int x, int y, int z) {
        IBlockState s = state(x, y, z);
        if (s.getMaterial() == Material.AIR) return false;
        AxisAlignedBB b = s.getCollisionBoundingBox(world, mp.setPos(x, y, z));
        if (b == Block.NULL_AABB || b == null) return false;
        if (!(b.minX <= 0 && b.minY <= 0 && b.minZ <= 0 && b.maxX >= 1 && b.maxY >= 1 && b.maxZ >= 1)) return false;
        // stairs and friends report a full bounding box but add several smaller boxes
        return boxesLocal(s, x, y, z).size() <= 1;
    }

    private List<AxisAlignedBB> boxesLocal(IBlockState s, int x, int y, int z) {
        List<AxisAlignedBB> out = new ArrayList<>(2);
        try {
            s.addCollisionBoxToList(world, new BlockPos(x, y, z), HUGE, out, null, false);
        } catch (RuntimeException e) {
            AxisAlignedBB b = s.getCollisionBoundingBox(world, new BlockPos(x, y, z));
            if (b != null && b != Block.NULL_AABB) out.add(b.offset(x, y, z));
        }
        return out;
    }

    /** World-space collision boxes of one block. */
    public List<AxisAlignedBB> boxes(int x, int y, int z) {
        if (y < 0) return Collections.singletonList(new AxisAlignedBB(x, y, z, x + 1, y + 1, z + 1));
        IBlockState s = state(x, y, z);
        if (s.getMaterial() == Material.AIR) return Collections.emptyList();
        if (!world.isBlockLoaded(mp.setPos(x, y, z), false)) return Collections.singletonList(new AxisAlignedBB(x, y, z, x + 1, y + 1, z + 1));
        return boxesLocal(s, x, y, z);
    }

    public boolean inside(Vector3d p) {
        int x = fl(p.x), y = fl(p.y), z = fl(p.z);
        if (!solid(x, y, z)) return false;
        if (fullCube(x, y, z)) return true;
        for (AxisAlignedBB b : boxes(x, y, z))
            if (p.x >= b.minX && p.x <= b.maxX && p.y >= b.minY && p.y <= b.maxY && p.z >= b.minZ && p.z <= b.maxZ) return true;
        return false;
    }

    /** Voxel DDA raycast from {@code o} along unit {@code d}; null when nothing within {@code maxDist} or origin is inside. */
    public Hit raycast(Vector3d o, Vector3d d, double maxDist) {
        if (inside(o)) return null;
        int x = fl(o.x), y = fl(o.y), z = fl(o.z);
        int sx = (int) Math.signum(d.x), sy = (int) Math.signum(d.y), sz = (int) Math.signum(d.z);
        double tdx = sx != 0 ? Math.abs(1.0 / d.x) : Double.POSITIVE_INFINITY;
        double tdy = sy != 0 ? Math.abs(1.0 / d.y) : Double.POSITIVE_INFINITY;
        double tdz = sz != 0 ? Math.abs(1.0 / d.z) : Double.POSITIVE_INFINITY;
        double tmx = sx > 0 ? (x + 1 - o.x) * tdx : (sx < 0 ? (o.x - x) * tdx : Double.POSITIVE_INFINITY);
        double tmy = sy > 0 ? (y + 1 - o.y) * tdy : (sy < 0 ? (o.y - y) * tdy : Double.POSITIVE_INFINITY);
        double tmz = sz > 0 ? (z + 1 - o.z) * tdz : (sz < 0 ? (o.z - z) * tdz : Double.POSITIVE_INFINITY);
        double t = 0.0;
        int axis = -1;
        for (int guard = 0; guard < 1024; guard++) {
            if (solid(x, y, z)) {
                if (fullCube(x, y, z)) {
                    if (axis >= 0) {
                        Vector3d n = new Vector3d(axis == 0 ? -sx : 0.0, axis == 1 ? -sy : 0.0, axis == 2 ? -sz : 0.0);
                        return new Hit(new Vector3d(o).fma(t, d), n, t, x, y, z);
                    }
                } else {
                    double tExit = Math.min(Math.min(tmx, tmy), Math.min(tmz, maxDist));
                    double[] hit = rayBoxes(o, d, boxes(x, y, z), t, tExit);
                    if (hit != null) return new Hit(new Vector3d(o).fma(hit[0], d), new Vector3d(hit[1], hit[2], hit[3]), hit[0], x, y, z);
                }
            }
            if (tmx < tmy && tmx < tmz) { x += sx; t = tmx; tmx += tdx; axis = 0; }
            else if (tmy < tmz) { y += sy; t = tmy; tmy += tdy; axis = 1; }
            else { z += sz; t = tmz; tmz += tdz; axis = 2; }
            if (t > maxDist) return null;
        }
        return null;
    }

    public boolean segmentClear(Vector3d a, Vector3d b) {
        Vector3d d = new Vector3d(b).sub(a);
        double l = d.length();
        return l < 1.0E-6 ? !inside(a) : raycast(a, d.div(l), l) == null;
    }

    private static double[] rayBoxes(Vector3d o, Vector3d d, List<AxisAlignedBB> boxes, double tMin, double tMax) {
        double[] best = null;
        for (AxisAlignedBB b : boxes) {
            double t0 = tMin - 1.0E-6, t1 = tMax + 1.0E-6, ns = 0.0;
            int n = -1;
            boolean miss = false;
            for (int a = 0; a < 3; a++) {
                double oa = a == 0 ? o.x : (a == 1 ? o.y : o.z);
                double da = a == 0 ? d.x : (a == 1 ? d.y : d.z);
                double lo = a == 0 ? b.minX : (a == 1 ? b.minY : b.minZ);
                double hi = a == 0 ? b.maxX : (a == 1 ? b.maxY : b.maxZ);
                if (Math.abs(da) < 1.0E-12) {
                    if (oa < lo || oa > hi) { miss = true; break; }
                } else {
                    double ta = (lo - oa) / da, tb = (hi - oa) / da, s = -1.0;
                    if (ta > tb) { double tmp = ta; ta = tb; tb = tmp; s = 1.0; }
                    if (ta > t0) { t0 = ta; n = a; ns = s; }
                    if (tb < t1) t1 = tb;
                    if (t0 > t1) { miss = true; break; }
                }
            }
            if (!miss && n >= 0 && (best == null || t0 < best[0]))
                best = new double[]{Math.max(t0, 0.0), n == 0 ? ns : 0.0, n == 1 ? ns : 0.0, n == 2 ? ns : 0.0};
        }
        return best;
    }

    public Surface surface(Vector3d p, double R) { return surface(p, R, new Surface()); }

    /** Nearest exposed collision surface within radius R, with a distance-weighted average normal. */
    public Surface surface(Vector3d p, double R, Surface out) {
        int x0 = fl(p.x - R), x1 = fl(p.x + R), y0 = fl(p.y - R), y1 = fl(p.y + R), z0 = fl(p.z - R), z1 = fl(p.z + R);
        double best = Double.POSITIVE_INFINITY, nx = 0, ny = 0, nz = 0, wsum = 0, bx = 0, by = 0, bz = 0;
        int cbx = 0, cby = 0, cbz = 0;
        boolean in = inside(p);
        for (int y = y0; y <= y1; y++)
            for (int z = z0; z <= z1; z++)
                for (int x = x0; x <= x1; x++) {
                    if (!solid(x, y, z)) continue;
                    if (fullCube(x, y, z) && fullCube(x + 1, y, z) && fullCube(x - 1, y, z) && fullCube(x, y + 1, z)
                            && fullCube(x, y - 1, z) && fullCube(x, y, z + 1) && fullCube(x, y, z - 1)) continue;
                    for (AxisAlignedBB s : boxes(x, y, z)) {
                        double qx = clamp(p.x, s.minX, s.maxX), qy = clamp(p.y, s.minY, s.maxY), qz = clamp(p.z, s.minZ, s.maxZ);
                        double dx = p.x - qx, dy = p.y - qy, dz = p.z - qz;
                        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (d < best) { best = d; bx = qx; by = qy; bz = qz; cbx = x; cby = y; cbz = z; }
                        if (d > 1.0E-5 && d < R) {
                            double w = (1.0 - d / R) * (1.0 - d / R) / (d + 0.15);
                            nx += dx / d * w; ny += dy / d * w; nz += dz / d * w; wsum += w;
                        }
                    }
                }
        out.dist = in ? 0.0 : best;
        out.closest.set(bx, by, bz);
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl > 1.0E-6) out.normal.set(nx / nl, ny / nl, nz / nl); else out.normal.set(0.0, 1.0, 0.0);
        out.found = best < Double.POSITIVE_INFINITY;
        out.coherence = wsum > 0.0 ? nl / wsum : 0.0;
        out.bx = cbx; out.by = cby; out.bz = cbz;
        out.block = out.found ? state(cbx, cby, cbz) : null;
        return out;
    }

    public static int fl(double v) { return (int) Math.floor(v); }

    public static double clamp(double v, double a, double b) { return v < a ? a : Math.min(v, b); }

    public static final class Hit {
        public final Vector3d point, normal;
        public final double dist;
        public final int cx, cy, cz;
        public Hit(Vector3d point, Vector3d normal, double dist, int cx, int cy, int cz) {
            this.point = point; this.normal = normal; this.dist = dist; this.cx = cx; this.cy = cy; this.cz = cz;
        }
        public Vector3d point() { return point; }
        public Vector3d normal() { return normal; }
        public double dist() { return dist; }
        public int cx() { return cx; }
        public int cy() { return cy; }
        public int cz() { return cz; }
    }

    public static final class Surface {
        public double dist = Double.POSITIVE_INFINITY;
        public double coherence;
        public final Vector3d closest = new Vector3d();
        public final Vector3d normal = new Vector3d(0.0, 1.0, 0.0);
        public boolean found;
        public IBlockState block;
        public int bx, by, bz;
    }
}

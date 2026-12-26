/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.build;

import net.minecraft.block.BlockLiquid;
import net.minecraft.block.state.*;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** Shapes of blocks around a place, and what can be done with them at once. */
public enum Brushes {
    CUBOID(3), SPHERE(1), CYLINDER(2), SURFACE(1), CLUSTER(1);

    public enum Tool {
        FILL, PLACE, REPLACE, CLEAR, OVERLAY, FLATTEN;
        public boolean needsBlock() { return this != CLEAR && this != FLATTEN; }
    }
    public enum Pattern { SOLID, CHECKERED, INVERSE_CHECKERED, CHANCE25, CHANCE50, CHANCE75 }
    public enum Where { MERGED, ATTACHED, INSERTED }

    /** how many numbers describe it */
    public final int numbers;
    Brushes(int n) { numbers = n; }
    /** spreads over blocks that touch each other */
    public boolean spreads() { return this == SURFACE || this == CLUSTER; }
    public int min(int n) { return this == SPHERE || this == CYLINDER && n == 0 ? 0 : 1; }
    public int max(int n) { return this == CUBOID ? 32 : this == CYLINDER ? 8 : 10; }
    public Tool[] tools() { return this == SURFACE ? new Tool[]{Tool.OVERLAY, Tool.REPLACE, Tool.CLEAR} : this == CLUSTER ? new Tool[]{Tool.REPLACE, Tool.CLEAR} : Tool.values(); }

    /** by how much the shape is moved off the block that was hit */
    public BlockPos offset(int a, int b, int c, EnumFacing side, Where w) {
        if (spreads() || w == Where.MERGED) return BlockPos.ORIGIN;
        boolean out = w == Where.ATTACHED, neg = side.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE;
        int n;
        if (this == CUBOID) {
            int size = side.getAxis() == EnumFacing.Axis.X ? a : side.getAxis() == EnumFacing.Axis.Y ? b : c;
            n = (size + (size == 0 ? 0 : out ? neg ? 2 : 1 : 0)) / 2;
        } else if (this == CYLINDER && side.getAxis() == EnumFacing.Axis.Y) n = (b + (b == 0 ? 0 : out ? neg ? 1 : 2 : neg ? 0 : -1)) / 2;
        else n = a + 1 + (out ? 0 : -1);
        return BlockPos.ORIGIN.offset(side, out ? n : -n);
    }

    /** all places it covers; for the two that spread {@code b} == 0 means over corners, {@code c} == 0 over other blocks */
    public List<BlockPos> cover(World w, BlockPos at, EnumFacing side, int a, int b, int c, Tool t) {
        List<BlockPos> l = new ArrayList<>();
        if (this == CUBOID) for (BlockPos p : BlockPos.getAllInBox(at.add((a - 1) / -2, (b - 1) / -2, (c - 1) / -2), at.add(a / 2, b / 2, c / 2))) l.add(p);
        else if (this == SPHERE) { for (BlockPos p : BlockPos.getAllInBox(at.add(-a - 1, -a - 1, -a - 1), at.add(a + 1, a + 1, a + 1))) if (p.distanceSq(at) < (a + .5) * (a + .5)) l.add(p); }
        else if (this == CYLINDER) {
            for (BlockPos p : BlockPos.getAllInBox(at.add(-a - 1, 0, -a - 1), at.add(a + 1, 0, a + 1)))
                if (p.distanceSq(at) < (a + .42) * (a + .42)) for (int y = 0; y < b; y++) l.add(p.up(y - b / 2));
        } else spread(w, at, side, a, b == 0, c == 0, t, l);
        l.removeIf(p -> w.isOutsideBuildHeight(p) || !w.isBlockLoaded(p));
        return l;
    }

    private void spread(World w, BlockPos at, EnumFacing side, int range, boolean corners, boolean any, Tool t, List<BlockPos> out) {
        IBlockState like = w.getBlockState(at);
        boolean replace = t != Tool.OVERLAY;
        List<BlockPos> steps = new ArrayList<>();
        for (BlockPos p : BlockPos.getAllInBox(-1, -1, -1, 1, 1, 1)) {
            int along = side.getAxis() == EnumFacing.Axis.X ? p.getX() : side.getAxis() == EnumFacing.Axis.Y ? p.getY() : p.getZ();
            if ((corners || Math.abs(p.getX()) + Math.abs(p.getY()) + Math.abs(p.getZ()) < 2) && (along == 0 || this == CLUSTER)) steps.add(p);
        }
        BlockPos start = replace ? at : at.offset(side);
        Deque<BlockPos> next = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        next.add(start);
        while (!next.isEmpty()) {
            BlockPos p = next.poll();
            if (!seen.add(p) || p.distanceSq(start) >= range * range) continue;
            IBlockState s = w.getBlockState(p), on = replace ? s : w.getBlockState(p.offset(side.getOpposite()));
            if (on.getBlock() != like.getBlock() && !any || free(w, replace ? p : p.offset(side.getOpposite()))) continue;
            if (replace) {
                if (s.getBlockHardness(w, p) == -1) continue;
                if (this == SURFACE && w.getBlockState(p.offset(side)).getBlockFaceShape(w, p.offset(side), side.getOpposite()) == BlockFaceShape.SOLID) continue;
            } else if (!free(w, p)) continue;
            out.add(p);
            for (BlockPos o : steps) next.add(p.add(o));
        }
    }

    public static void thin(List<BlockPos> l, Pattern p, Random r) {
        Predicate<BlockPos> gone;
        switch (p) {
            case CHANCE25: gone = x -> r.nextBoolean() || r.nextBoolean(); break;
            case CHANCE50: gone = x -> r.nextBoolean(); break;
            case CHANCE75: gone = x -> r.nextBoolean() && r.nextBoolean(); break;
            case CHECKERED: gone = x -> (x.getX() + x.getY() + x.getZ()) % 2 == 0; break;
            case INVERSE_CHECKERED: gone = x -> (x.getX() + x.getY() + x.getZ()) % 2 != 0; break;
            default: return;
        }
        l.removeIf(gone);
    }

    private static boolean free(World w, BlockPos p) { return w.getBlockState(p).getBlock().isReplaceable(w, p); }

    /** @param may whether the player may change this place; {@code put} is called after each block was set */
    public void run(World w, List<BlockPos> l, EnumFacing side, Tool t, @Nullable IBlockState s, Predicate<BlockPos> may, Consumer<BlockPos> put) {
        // the shape already lies on top
        if (spreads() && t == Tool.OVERLAY) t = Tool.PLACE;
        if (t == Tool.FLATTEN) { l.removeIf(may.negate()); flatten(w, l, side); return; }
        for (BlockPos p : l) {
            if (t == Tool.OVERLAY) { if (free(w, p) || w.getBlockState(p) == s) continue; p = p.up(); }
            boolean free = free(w, p);
            if ((t == Tool.FILL || t == Tool.OVERLAY) && !free || t == Tool.REPLACE && free || !may.test(p)) continue;
            if (t == Tool.CLEAR) { w.setBlockToAir(p); continue; }
            w.setBlockState(p, s);
            put.accept(p);
        }
    }

    // ---- flatten: the heights are blurred ----

    private static final float[] BLUR = {.06136f, .24477f, .38774f, .24477f, .06136f};
    private static int along(BlockPos p, EnumFacing.Axis a) { return a == EnumFacing.Axis.X ? p.getX() : a == EnumFacing.Axis.Y ? p.getY() : p.getZ(); }
    private static int first(BlockPos p, EnumFacing.Axis a) { return a == EnumFacing.Axis.X ? p.getZ() : p.getX(); }
    private static int second(BlockPos p, EnumFacing.Axis a) { return a == EnumFacing.Axis.Y ? p.getZ() : p.getY(); }

    private static void flatten(World w, List<BlockPos> l, EnumFacing side) {
        EnumFacing.Axis a = side.getAxis();
        int up = side.getAxisDirection().getOffset(), x0 = Integer.MAX_VALUE, y0 = x0, low = x0, x1 = Integer.MIN_VALUE, y1 = x1, high = x1;
        final int none = Integer.MIN_VALUE, full = Integer.MAX_VALUE;
        for (BlockPos p : l) { x0 = Math.min(x0, first(p, a)); x1 = Math.max(x1, first(p, a)); y0 = Math.min(y0, second(p, a)); y1 = Math.max(y1, second(p, a)); }
        if (l.isEmpty()) return;
        Integer[][] h = new Integer[x1 - x0 + 1][y1 - y0 + 1];
        List<BlockPos> tops = new ArrayList<>();
        for (BlockPos p : l) {
            int i = first(p, a) - x0, j = second(p, a) - y0;
            Integer v = h[i][j];
            if (free(w, p)) { if (v == null) h[i][j] = none; continue; }
            p = p.offset(side);
            if (!free(w, p)) { if (v == null || v == none) h[i][j] = full; continue; }
            tops.add(p);
            int c = along(p, a);
            if (v == null || v == none || v == full || v * up < c * up) { h[i][j] = c; low = Math.min(low, c); high = Math.max(high, c); }
        }
        if (tops.isEmpty()) return;
        for (Integer[] r : h) for (int j = 0; j < r.length; j++) if (r[j] != null) r[j] = r[j] == full ? up == 1 ? high + 2 : low - 2 : r[j] == none ? up == 1 ? low - 2 : high + 2 : r[j];
        for (BlockPos p : tops) {
            int i = first(p, a) - x0, j = second(p, a) - y0;
            float sum = 0;
            for (int m = -2; m <= 2; m++) for (int n = -2; n <= 2; n++) {
                Integer v = i + m < 0 || i + m >= h.length || j + n < 0 || j + n >= h[0].length ? null : h[i + m][j + n];
                sum += BLUR[m + 2] * BLUR[n + 2] * (v == null ? h[i][j] : v);
            }
            int now = along(p, a) * up, to = MathHelper.floor(sum + .5f) * up;
            IBlockState s = w.getBlockState(p);
            for (int n = 0; now > to && n < 1000; n++, now--) {
                BlockPos b = p.offset(side.getOpposite());
                w.setBlockState(b, s);
                w.setBlockState(p, s.getBlock() instanceof BlockLiquid ? s : Blocks.AIR.getDefaultState());
                p = b;
            }
            for (int n = 0; now < to && n < 1000; n++, now++) {
                BlockPos b = p.offset(side);
                if (!(s.getBlock() instanceof BlockLiquid)) w.setBlockState(b, s);
                w.setBlockState(p, w.getBlockState(p.offset(side.getOpposite())));
                p = b;
            }
        }
    }
}

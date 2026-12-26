/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.multi;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import javax.annotation.Nullable;
import java.util.*;

/** Forms the largest bodies out of {@link IMultiTile}s and takes them apart. Server. */
public final class MultiBlocks {
    private MultiBlocks() {}

    @Nullable
    private static IMultiTile at(IBlockAccess w, BlockPos p, Class<?> kind) {
        TileEntity t = w.getTileEntity(p);
        return t != null && t.getClass() == kind && !t.isInvalid() ? (IMultiTile) t : null;
    }
    private static TileEntity tile(IMultiTile t) { return (TileEntity) t; }

    /** the block with the contents; null if its chunk is missing */
    @Nullable
    public static IMultiTile origin(IMultiTile t) { return t.multiOrigin().equals(tile(t).getPos()) ? t : at(tile(t).getWorld(), t.multiOrigin(), t.getClass()); }

    public static boolean joined(IBlockAccess w, BlockPos a, BlockPos b) {
        TileEntity s = w.getTileEntity(a), t = w.getTileEntity(b);
        return s instanceof IMultiTile && t != null && s.getClass() == t.getClass() && ((IMultiTile) s).multiOrigin().equals(((IMultiTile) t).multiOrigin());
    }

    private static BlockPos part(BlockPos o, EnumFacing.Axis a, int along, int i, int j) {
        switch (a) { case X: return o.add(along, i, j); case Y: return o.add(i, along, j); default: return o.add(i, j, along); }
    }

    /** after a block was placed: looks at all corners that a body with it could have */
    public static void form(IMultiTile start) {
        TileEntity st = tile(start);
        World w = st.getWorld();
        EnumFacing.Axis axis = start.multiAxis();
        Class<?> kind = start.getClass();
        int reach = start.multiMaxWidth();
        BlockPos s = st.getPos();
        Set<BlockPos> visited = new HashSet<>();
        Deque<BlockPos> frontier = new ArrayDeque<>();
        List<IMultiTile> found = new ArrayList<>();
        Map<IMultiTile, Integer> size = new IdentityHashMap<>();
        frontier.add(s);
        while (!frontier.isEmpty()) {
            BlockPos p = frontier.poll();
            IMultiTile t = visited.add(p) ? at(w, p, kind) : null;
            if (t == null) continue;
            int n = best(t)[1];
            if (n > 1) { found.add(t); size.put(t, n); }
            for (EnumFacing.Axis a : EnumFacing.Axis.values()) {
                BlockPos q = p.offset(EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.NEGATIVE, a));
                if (a == axis || along(s, a) - along(q, a) < reach) frontier.add(q);
            }
        }
        found.sort((a, b) -> size.get(b) - size.get(a));
        for (IMultiTile t : found) create(t);
    }

    private static int along(BlockPos p, EnumFacing.Axis a) { return a == EnumFacing.Axis.X ? p.getX() : a == EnumFacing.Axis.Y ? p.getY() : p.getZ(); }

    /** @return width and number of blocks of the largest body with this corner */
    private static int[] best(IMultiTile t) {
        if (!t.multiOrigin().equals(tile(t).getPos())) return new int[]{1, 0};
        int width = 1, most = -1;
        for (int i = 1; i <= t.multiMaxWidth(); i++) {
            int n = length(t, i) * i * i;
            if (n >= most) { most = n; width = i; }
        }
        return new int[]{width, most};
    }

    private static int length(IMultiTile t, int width) {
        World w = tile(t).getWorld();
        BlockPos o = tile(t).getPos();
        EnumFacing.Axis a = t.multiAxis();
        FluidStack fluid = t.multiFluid();
        for (int n = 0; n < t.multiMaxLength(width); n++) for (int i = 0; i < width; i++) for (int j = 0; j < width; j++) {
            IMultiTile p = at(w, part(o, a, n, i, j), t.getClass()), c = p == null ? null : origin(p);
            if (c == null || c.multiAxis() != a) return n;
            int cw = c.multiWidth();
            if (cw > width || cw == width && c.multiLength() == t.multiMaxLength(width)) return n;
            BlockPos q = c.multiOrigin();
            // nothing may stick out at the sides
            if (!q.equals(o)) for (EnumFacing.Axis x : EnumFacing.Axis.values())
                if (x != a && (along(q, x) < along(o, x) || along(q, x) + cw > along(o, x) + width)) return n;
            FluidStack f = c.multiFluid();
            if (fluid != null && f != null && !fluid.isFluidEqual(f)) return n;
            if (fluid == null) fluid = f;
        }
        return t.multiMaxLength(width);
    }

    private static void create(IMultiTile t) {
        int[] b = best(t);
        if (b[1] < 1) return;
        int width = b[0], length = b[1] / width / width;
        if (t.multiWidth() == width && t.multiLength() == length) return;
        World w = tile(t).getWorld();
        BlockPos o = tile(t).getPos();
        split(t);
        t.multiRoom(b[1]);
        List<IMultiTile> parts = new ArrayList<>();
        for (int n = 0; n < length; n++) for (int i = 0; i < width; i++) for (int j = 0; j < width; j++) {
            IMultiTile p = at(w, part(o, t.multiAxis(), n, i, j), t.getClass());
            if (p == null) continue;
            parts.add(p);
            if (p == t) continue;
            // a column that was one body before gives everything at once
            IMultiTile c = origin(p);
            if (c != null && c != t) {
                t.multiCopy(c);
                FluidStack f = c.multiFluid();
                if (f != null) { f = f.copy(); c.multiClear(); t.multiFill(f); }
                split(c);
            }
        }
        for (IMultiTile p : parts) p.multiJoin(o, width, length);
        for (IMultiTile p : parts) p.multiDone();
    }

    /** the body falls apart; each block keeps its share. A block that is gone already loses what it held */
    public static void split(IMultiTile any) {
        IMultiTile t = origin(any);
        if (t == null) return;
        int width = t.multiWidth(), length = t.multiLength();
        if (width == 1 && length == 1) return;
        World w = tile(t).getWorld();
        BlockPos o = tile(t).getPos();
        FluidStack f = t.multiFluid();
        int per = t.multiPerBlock(), left = f == null ? 0 : f.amount;
        if (f != null) f = f.copy();
        t.multiClear();
        for (int n = 0; n < length; n++) for (int i = 0; i < width; i++) for (int j = 0; j < width; j++) {
            IMultiTile p = at(w, part(o, t.multiAxis(), n, i, j), t.getClass());
            if (p == null || !p.multiOrigin().equals(o)) continue;
            p.multiCopy(t);
            p.multiLeave();
            p.multiRoom(1);
            int give = Math.min(left, per);
            if (give > 0) { p.multiFill(new FluidStack(f, give)); left -= give; }
        }
    }
}

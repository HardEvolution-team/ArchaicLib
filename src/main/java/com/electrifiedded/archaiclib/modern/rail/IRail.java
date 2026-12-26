/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.rail;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** A block with rails on it. */
public interface IRail {
    RailShape railShape(IBlockAccess w, BlockPos p, IBlockState s);
    /** sixteenths that this end lies higher */
    default int railLift(IBlockAccess w, BlockPos p, Vec3d end) { return 0; }
    default Collection<Curve> railCurves(IBlockAccess w, BlockPos p) { return Collections.emptyList(); }
    /** the rail behind a portal */
    @Nullable default Twin railTwin(IBlockAccess w, BlockPos p) { return null; }

    final class Twin { public final int dim; public final BlockPos pos; public Twin(int d, BlockPos p) { dim = d; pos = p; } }

    @Nullable static IRail at(IBlockAccess w, BlockPos p) { Block b = w.getBlockState(p).getBlock(); return b instanceof IRail ? (IRail) b : null; }
    static Vec3d middle(BlockPos p, RailShape s) { return RailMath.floor(p).add(0, s.slope() ? .5 : 0, 0); }
    /** where a bend starts that leaves along an axis */
    static Vec3d bendStart(BlockPos p, Vec3d axis) { return new Vec3d(p).add(.5, axis.y != 0 ? .5 : 0, .5).add(axis.scale(.5)); }

    /** ends of the rails in a block, or those that are reached from one of them */
    static List<RailSpot.Found> ends(World w, BlockPos p, boolean straight, @Nullable RailSpot from) { return ends(w, p, w.getBlockState(p), straight, from); }
    /** the same for a state that is no longer there */
    static List<RailSpot.Found> ends(World w, BlockPos p, IBlockState state, boolean straight, @Nullable RailSpot from) {
        List<RailSpot.Found> r = new ArrayList<>();
        IRail b = state.getBlock() instanceof IRail ? (IRail) state.getBlock() : null;
        if (b == null) return r;
        int dim = w.provider.getDimension();
        RailShape s = b.railShape(w, p, state);
        Vec3d m = middle(p, s);
        boolean junction = s.junction();
        for (Vec3d a : s.axes) {
            if (junction) for (int i = -1; i < 2; i += 2) both(r, from, m.add(a.scale(i * .5)), dim, 0, m, dim, 0, null, a, s.normal, s.normal);
            else { Vec3d x = m.add(a.scale(.5)), y = m.subtract(a.scale(.5)); both(r, from, x, dim, b.railLift(w, p, x), y, dim, b.railLift(w, p, y), null, a, s.normal, s.normal); }
        }
        if (straight) return r;
        for (Curve c : b.railCurves(w, p)) both(r, from, c.starts[0], dim, c.lift[0], c.starts[1], dim, c.lift[1], c, null, c.normals[0], c.normals[1]);
        Twin t = b.railTwin(w, p);
        World o = t == null || w.isRemote ? null : net.minecraftforge.common.DimensionManager.getWorld(t.dim);
        IRail q = o == null ? null : at(o, t.pos);
        if (q == null) return r;
        RailShape u = q.railShape(o, t.pos, o.getBlockState(t.pos));
        both(r, from, m.add(s.axes.get(0).scale(.5)), dim, 0, middle(t.pos, u).add(u.axes.get(0).scale(.5)), t.dim, 0, null, s.axes.get(0), s.normal, u.normal);
        return r;
    }
    static void both(List<RailSpot.Found> r, @Nullable RailSpot from, Vec3d a, int da, int la, Vec3d b, int db, int lb, @Nullable Curve c, @Nullable Vec3d axis, Vec3d na, Vec3d nb) {
        RailSpot.Found x = new RailSpot.Found(a, da, la, c, da != db, axis, na), y = new RailSpot.Found(b, db, lb, c == null ? null : c.other(), da != db, axis, nb);
        // a bend is kept as it is seen from where the way comes from
        if (from == null) { r.add(x); r.add(y); return; }
        if (x.equals(from)) r.add(c == null ? y : new RailSpot.Found(b, db, lb, c, true, null, nb));
        else if (y.equals(from)) r.add(c == null ? x : new RailSpot.Found(a, da, la, c.other(), true, null, na));
    }
    /** all that is reached from an end of a rail */
    static List<RailSpot.Found> walk(World w, RailSpot from, boolean straight) {
        List<RailSpot.Found> r = new ArrayList<>();
        World o = w.provider.getDimension() == from.dim || w.isRemote ? w : net.minecraftforge.common.DimensionManager.getWorld(from.dim);
        if (o != null) for (BlockPos p : from.around()) if (at(o, p) != null) r.addAll(ends(o, p, straight, from));
        return r;
    }
}

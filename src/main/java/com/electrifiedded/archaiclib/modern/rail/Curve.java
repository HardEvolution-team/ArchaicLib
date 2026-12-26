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

/** A bend between two rails; the first end is the block that holds it. */
public final class Curve {
    public final BlockPos[] ends;
    public final Vec3d[] starts, axes, normals;
    /** sixteenths that an end lies higher */
    public int[] lift = {0, 0};
    /** of the two copies this one is drawn and pays */
    public final boolean primary, girder;
    private Vec3d pull1, pull2;
    private double length, handle, radius;
    private float[] steps;
    private int segments;
    private AxisAlignedBB bounds;

    public Curve(BlockPos[] e, Vec3d[] s, Vec3d[] a, Vec3d[] n, boolean primary, boolean girder) { ends = e; starts = s; axes = a; normals = n; this.primary = primary; this.girder = girder; }
    private static Vec3d[] swap(Vec3d[] v) { return new Vec3d[]{v[1], v[0]}; }
    /** the same bend seen from its other end */
    public Curve other() { Curve c = new Curve(new BlockPos[]{ends[1], ends[0]}, swap(starts), swap(axes), swap(normals), !primary, girder); c.lift = new int[]{lift[1], lift[0]}; return c; }
    public Curve copy() { return other().other(); }
    /** after its ends were moved */
    public void moved() { pull1 = null; }
    public BlockPos target() { return ends[1]; }
    public boolean is(@Nullable Curve o) { return o != null && ends[1].equals(o.ends[1]) && near(starts, o.starts) && near(axes, o.axes) && girder == o.girder; }
    private static boolean near(Vec3d[] a, Vec3d[] b) { return a[0].squareDistanceTo(b[0]) < 1e-8 && a[1].squareDistanceTo(b[1]) < 1e-8; }
    public int liftAt(Vec3d end) { return sameEnd(starts[0], end) ? lift[0] : sameEnd(starts[1], end) ? lift[1] : 0; }
    public static boolean sameEnd(Vec3d a, Vec3d b) { return RailMath.flat(new RailSpot(a, 0).at()).squareDistanceTo(RailMath.flat(new RailSpot(b, 0).at())) < 1 / 512.; }

    private Curve ready() {
        if (pull1 != null) return this;
        Vec3d a = starts[0], b = starts[1], x = axes[0].normalize(), y = axes[1].normalize();
        handles(a, b, x, y);
        Vec3d p1 = x.scale(handle).add(a), p2 = y.scale(handle).add(b), was = a;
        length = 0;
        for (int i = 1; i <= 16; i++) { Vec3d v = RailMath.bezier(a, b, p1, p2, i / 16.); length += v.distanceTo(was); was = v; }
        segments = Math.max(1, (int) (length * 2));
        steps = new float[segments + 1];
        steps[0] = 1;
        float sum = 0;
        AxisAlignedBB box = RailMath.box(a, b);
        was = a;
        for (int i = 1; i <= segments; i++) {
            float t = i / (float) segments;
            Vec3d v = RailMath.bezier(a, b, p1, p2, t);
            box = box.union(RailMath.box(v, v));
            sum += v.distanceTo(was) / length;
            steps[i] = t / sum;
            was = v;
        }
        bounds = box.grow(1.375);
        pull2 = p2;
        pull1 = p1;
        return this;
    }
    private void handles(Vec3d a, Vec3d b, Vec3d x, Vec3d y) {
        Vec3d cx = x.crossProduct(RailMath.UP), cy = y.crossProduct(RailMath.UP);
        radius = 0;
        double full = Math.PI * 2, angle = (MathHelper.atan2(-y.z, -y.x) - MathHelper.atan2(x.z, x.x) + full) % full;
        if (Math.abs(full - angle) < Math.abs(angle)) angle = full - angle;
        // atan2 of the game is a table: a straight line is not exactly one
        if (Math.abs(angle) < 1e-3) {
            double[] m = RailMath.meet(a, b, x, cy, Axis.Y);
            if (m != null) {
                double t = Math.abs(m[0]), u = Math.abs(m[1]), lo = Math.min(t, u), hi = Math.max(t, u);
                if (lo > 1.2 && hi / lo > 1 && hi / lo < 3) { handle = hi - lo; return; }
            }
            handle = b.distanceTo(a) / 3;
            return;
        }
        double[] m = RailMath.meet(a, b, cx, cy, Axis.Y);
        if (m == null) { handle = b.distanceTo(a) / 3; return; }
        radius = Math.abs(m[1]);
        handle = radius * 4 / 3 * Math.tan(angle / 4);
        if (RailMath.same(handle, 0)) handle = 1;
    }
    public double length() { return ready().length; }
    public int segments() { return ready().segments; }
    public double radius() { return ready().radius; }
    public AxisAlignedBB bounds() { return ready().bounds; }
    /** t of a joint so that all segments are of one length */
    public float t(int i) { return ready().segments == i ? 1 : i * steps[i] / segments; }
    public Vec3d at(double t) { ready(); return RailMath.bezier(starts[0], starts[1], pull1, pull2, t); }
    public Vec3d ahead(double t) { ready(); return RailMath.slope(starts[0], starts[1], pull1, pull2, t).normalize(); }
    /** t after a way (as a part of the whole length) */
    public double go(double t, double part) { ready(); return t + part / (RailMath.slope(starts[0], starts[1], pull1, pull2, t).length() / length); }
    Vec3d face(double t) { return normals[0].squareDistanceTo(normals[1]) < 1e-9 ? normals[0] : RailMath.slerp(t, normals[0], normals[1]); }
    /** to the side */
    public Vec3d side(double t) { return face(t).crossProduct(ahead(t)).normalize(); }
    public Vec3d normal(double t) { return ahead(t).crossProduct(side(t)); }
    public int cost() { return (segments() + 1) / 2; }

    /** the blocks below it, relative to its first end, with the height of the rail there */
    public Map<BlockPos, Double> under() {
        Map<BlockPos, Double> r = new LinkedHashMap<>();
        Vec3d o = new Vec3d(ends[0]);
        for (int i = 0; i < segments(); i++) {
            double t = (t(i) + t(i + 1)) / 2;
            Vec3d v = at(t).subtract(o).add(0, 3 / 16., 0).add(face(t).scale(-.25));
            BlockPos k = new BlockPos(MathHelper.floor(v.x), 0, MathHelper.floor(v.z));
            Double was = r.get(k);
            if (was == null || was > v.y) r.put(k, v.y);
        }
        return r;
    }

    public NBTTagCompound write(BlockPos from) {
        NBTTagCompound t = new NBTTagCompound();
        Vec3d o = new Vec3d(from);
        t.setLong("From", ends[0].subtract(from).toLong());
        t.setLong("To", ends[1].subtract(from).toLong());
        t.setTag("Starts", RailMath.pair(new Vec3d[]{starts[0].subtract(o), starts[1].subtract(o)}));
        t.setTag("Axes", RailMath.pair(axes));
        t.setTag("Normals", RailMath.pair(normals));
        t.setBoolean("Primary", primary);
        t.setBoolean("Girder", girder);
        t.setIntArray("Lift", lift);
        return t;
    }
    public static Curve read(NBTTagCompound t, BlockPos from) {
        Vec3d o = new Vec3d(from);
        Vec3d[] s = RailMath.pair(t.getCompoundTag("Starts"));
        Curve c = new Curve(new BlockPos[]{BlockPos.fromLong(t.getLong("From")).add(from), BlockPos.fromLong(t.getLong("To")).add(from)}, new Vec3d[]{s[0].add(o), s[1].add(o)}, RailMath.pair(t.getCompoundTag("Axes")), RailMath.pair(t.getCompoundTag("Normals")), t.getBoolean("Primary"), t.getBoolean("Girder"));
        int[] l = t.getIntArray("Lift");
        if (l.length == 2) c.lift = l;
        return c;
    }
}

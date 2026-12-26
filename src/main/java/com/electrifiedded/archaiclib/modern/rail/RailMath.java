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

/** Bends, crossings of lines, vectors in nbt. */
public final class RailMath {
    private RailMath() {}
    public static final Vec3d UP = new Vec3d(0, 1, 0);
    public static boolean same(double a, double b) { return Math.abs(a - b) < 1e-5; }
    public static Vec3d lerp(double t, Vec3d a, Vec3d b) { return a.add(b.subtract(a).scale(t)); }
    public static Vec3d flat(Vec3d v) { return new Vec3d(v.x, 0, v.z); }
    public static Vec3d floor(BlockPos p) { return new Vec3d(p).add(.5, 0, .5); }
    public static BlockPos plus(BlockPos p, Vec3d v) { return p.add(MathHelper.floor(v.x + 1e-6), MathHelper.floor(v.y + 1e-6), MathHelper.floor(v.z + 1e-6)); }
    /** p1 to p2, q1 and q2 pull it */
    public static Vec3d bezier(Vec3d p1, Vec3d p2, Vec3d q1, Vec3d q2, double t) { double u = 1 - t; return p1.scale(u * u * u).add(q1.scale(3 * u * u * t)).add(q2.scale(3 * u * t * t)).add(p2.scale(t * t * t)); }
    public static Vec3d slope(Vec3d p1, Vec3d p2, Vec3d q1, Vec3d q2, double t) { double s = t * t; return p1.scale(-3 * s + 6 * t - 3).add(q1.scale(9 * s - 12 * t + 3)).add(q2.scale(-9 * s + 6 * t)).add(p2.scale(3 * s)); }
    public static Vec3d slerp(double t, Vec3d a, Vec3d b) { double o = Math.acos(MathHelper.clamp(a.dotProduct(b), -1, 1)), s = Math.sin(o); return s < 1e-6 ? a : a.scale(Math.sin((1 - t) * o) / s).add(b.scale(Math.sin(t * o) / s)); }
    /** how far along r from p1 and along s from p2 the lines meet, seen along an axis; null = side by side */
    @Nullable
    public static double[] meet(Vec3d p1, Vec3d p2, Vec3d r, Vec3d s, Axis seen) {
        if (seen == Axis.X) { p1 = new Vec3d(p1.y, 0, p1.z); p2 = new Vec3d(p2.y, 0, p2.z); r = new Vec3d(r.y, 0, r.z); s = new Vec3d(s.y, 0, s.z); }
        if (seen == Axis.Z) { p1 = new Vec3d(p1.x, 0, p1.y); p2 = new Vec3d(p2.x, 0, p2.y); r = new Vec3d(r.x, 0, r.y); s = new Vec3d(s.x, 0, s.y); }
        double c = r.x * s.z - r.z * s.x, x = p2.x - p1.x, z = p2.z - p1.z;
        return same(c, 0) ? null : new double[]{(x * s.z - z * s.x) / c, (x * r.z - z * r.x) / c};
    }
    /** the same for two pieces of line, from a1 to a2 and from b1 to b2 */
    @Nullable
    public static double[] cross(Vec3d a1, Vec3d a2, Vec3d b1, Vec3d b2) {
        Vec3d a = a2.subtract(a1), b = b2.subtract(b1);
        double[] m = meet(a1, b1, a.normalize(), b.normalize(), Axis.Y);
        return m == null || m[0] < 0 || m[1] < 0 || m[0] > a.length() || m[1] > b.length() ? null : m;
    }
    /** yaw, pitch and roll in degrees of a piece of rail; its model lies along z */
    public static float[] angles(Vec3d normal, Vec3d d) {
        double flat = Math.sqrt(d.x * d.x + d.z * d.z), yaw = MathHelper.atan2(d.x, d.z), pitch = MathHelper.atan2(flat, d.y) - Math.PI / 2;
        // up of a piece turned so far, compared with the normal
        Vec3d side = new Vec3d(Math.cos(yaw), 0, -Math.sin(yaw)), up = d.normalize().crossProduct(side);
        double roll = MathHelper.atan2(-normal.dotProduct(side), normal.dotProduct(up));
        return new float[]{(float) Math.toDegrees(yaw), (float) Math.toDegrees(pitch), Math.abs(roll) < 1e-4 ? 0 : (float) Math.toDegrees(roll)};
    }
    public static NBTTagList write(Vec3d v) { NBTTagList l = new NBTTagList(); l.appendTag(new NBTTagDouble(v.x)); l.appendTag(new NBTTagDouble(v.y)); l.appendTag(new NBTTagDouble(v.z)); return l; }
    public static Vec3d read(NBTTagList l) { return new Vec3d(l.getDoubleAt(0), l.getDoubleAt(1), l.getDoubleAt(2)); }
    public static NBTTagCompound pair(Vec3d[] v) { NBTTagCompound t = new NBTTagCompound(); t.setTag("A", write(v[0])); t.setTag("B", write(v[1])); return t; }
    public static Vec3d[] pair(NBTTagCompound t) { return new Vec3d[]{read(t.getTagList("A", 6)), read(t.getTagList("B", 6))}; }
    /** the constructor with two points and getCenter() are for clients only */
    public static net.minecraft.util.math.AxisAlignedBB box(Vec3d a, Vec3d b) { return new net.minecraft.util.math.AxisAlignedBB(a.x, a.y, a.z, b.x, b.y, b.z); }
    public static Vec3d center(net.minecraft.util.math.AxisAlignedBB b) { return new Vec3d((b.minX + b.maxX) / 2, (b.minY + b.maxY) / 2, (b.minZ + b.maxZ) / 2); }
}

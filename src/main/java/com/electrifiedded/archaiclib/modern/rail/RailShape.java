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

/** Where the rails of one block lead to. */
public enum RailShape implements IStringSerializable {
    ZO(0, v(0, 0, 1)), XO(0, v(1, 0, 0)), PD(0, v(1, 0, 1)), ND(0, v(-1, 0, 1)),
    AN(180, v(0, 1, -1), v(0, 1, 1)), AS(0, v(0, 1, 1), v(0, 1, -1)), AE(270, v(1, 1, 0), v(-1, 1, 0)), AW(90, v(-1, 1, 0), v(1, 1, 0)),
    CR_O(v(0, 0, 1), v(1, 0, 0)), CR_D(v(1, 0, 1), v(-1, 0, 1)),
    CR_PDX(v(1, 0, 0), v(1, 0, 1)), CR_PDZ(v(0, 0, 1), v(1, 0, 1)), CR_NDX(v(1, 0, 0), v(-1, 0, 1)), CR_NDZ(v(0, 0, 1), v(-1, 0, 1)),
    TN(180, v(0, 0, -1)), TS(0, v(0, 0, 1)), TE(270, v(1, 0, 0)), TW(90, v(-1, 0, 0));

    public final List<Vec3d> axes;
    public final Vec3d normal;
    public final int angle;
    RailShape(int angle, Vec3d axis) { this(angle, axis, v(0, 1, 0)); }
    RailShape(int angle, Vec3d axis, Vec3d normal) { this.angle = angle; axes = Collections.singletonList(axis); this.normal = normal.normalize(); }
    RailShape(Vec3d a, Vec3d b) { angle = 0; axes = Collections.unmodifiableList(Arrays.asList(a, b)); normal = v(0, 1, 0); }
    private static Vec3d v(double x, double y, double z) { return new Vec3d(x, y, z); }

    @Override public String getName() { return name().toLowerCase(Locale.ROOT); }
    public boolean junction() { return axes.size() > 1; }
    public boolean portal() { return ordinal() >= TN.ordinal(); }
    public boolean slope() { return axes.get(0).y != 0; }
    public static RailShape portal(EnumFacing f) { return f == EnumFacing.EAST ? TE : f == EnumFacing.NORTH ? TN : f == EnumFacing.SOUTH ? TS : TW; }
    @Nullable public EnumFacing portalSide() { return portal() ? EnumFacing.getFacingFromVector((float) axes.get(0).x, 0, (float) axes.get(0).z) : null; }

    private static RailShape of(boolean junction, boolean portal, Vec3d... a) {
        for (RailShape s : values()) {
            if (s.junction() != junction || s.portal() != portal) continue;
            boolean all = true;
            for (Vec3d v : a) { boolean any = false; for (Vec3d w : s.axes) any |= w.squareDistanceTo(v) < .01 || !portal && v.y == 0 && w.squareDistanceTo(v.scale(-1)) < .01; all &= any; }
            if (all) return s;
        }
        return ZO;
    }
    private RailShape map(Function<Vec3d, Vec3d> f) { Vec3d[] a = new Vec3d[axes.size()]; for (int i = 0; i < a.length; i++) a[i] = f.apply(axes.get(i)); return of(junction(), portal(), a); }
    public RailShape rotate(Rotation r) {
        switch (r) {
            case CLOCKWISE_90: return map(v -> v(-v.z, v.y, v.x));
            case CLOCKWISE_180: return map(v -> v(-v.x, v.y, -v.z));
            case COUNTERCLOCKWISE_90: return map(v -> v(v.z, v.y, -v.x));
            default: return this;
        }
    }
    public RailShape mirror(Mirror m) { return m == Mirror.NONE ? this : m == Mirror.FRONT_BACK ? map(v -> v(-v.x, v.y, v.z)) : map(v -> v(v.x, v.y, -v.z)); }
    /** two rails in one block; null = they do not go together */
    @Nullable
    public RailShape with(RailShape o) {
        if (junction() || o.junction() || portal() || o.portal() || slope() || o.slope() || this == o) return null;
        return of(true, false, axes.get(0), o.axes.get(0));
    }
    /** the axis that a look goes along most, and in [1].x whether against it (1) or with it (-1) */
    public Vec3d[] nearest(Vec3d look) {
        Vec3d best = axes.get(0);
        double d = 1e9;
        for (Vec3d a : axes) for (int i = -1; i < 2; i += 2) { double e = a.normalize().distanceTo(look.scale(i)); if (e <= d) { d = e; best = a; } }
        return new Vec3d[]{best, v(look.dotProduct(RailMath.flat(best).normalize()) < 0 ? 1 : -1, 0, 0)};
    }
}

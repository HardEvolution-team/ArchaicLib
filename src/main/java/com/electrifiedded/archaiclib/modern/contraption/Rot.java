/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.Vec3d;

/** A rotation as 3x3 matrix; angles in degrees, the same sense as GL. */
public final class Rot {
    public static final Rot NONE = new Rot(1, 0, 0, 0, 1, 0, 0, 0, 1);
    public final double a, b, c, d, e, f, g, h, i;

    private Rot(double a, double b, double c, double d, double e, double f, double g, double h, double i) { this.a = a; this.b = b; this.c = c; this.d = d; this.e = e; this.f = f; this.g = g; this.h = h; this.i = i; }

    public static Rot of(EnumFacing.Axis axis, double deg) {
        if (axis == null || deg % 360 == 0) return NONE;
        double r = Math.toRadians(deg), s = Math.sin(r), c = Math.cos(r);
        switch (axis) {
            case X: return new Rot(1, 0, 0, 0, c, -s, 0, s, c);
            case Y: return new Rot(c, 0, s, 0, 1, 0, -s, 0, c);
            default: return new Rot(c, -s, 0, s, c, 0, 0, 0, 1);
        }
    }

    /** first {@code o}, then this */
    public Rot after(Rot o) {
        if (o == NONE) return this;
        if (this == NONE) return o;
        return new Rot(a * o.a + b * o.d + c * o.g, a * o.b + b * o.e + c * o.h, a * o.c + b * o.f + c * o.i,
                d * o.a + e * o.d + f * o.g, d * o.b + e * o.e + f * o.h, d * o.c + e * o.f + f * o.i,
                g * o.a + h * o.d + i * o.g, g * o.b + h * o.e + i * o.h, g * o.c + h * o.f + i * o.i);
    }

    public Vec3d turn(Vec3d v) { return this == NONE ? v : new Vec3d(a * v.x + b * v.y + c * v.z, d * v.x + e * v.y + f * v.z, g * v.x + h * v.y + i * v.z); }
    public Vec3d back(Vec3d v) { return this == NONE ? v : new Vec3d(a * v.x + d * v.y + g * v.z, b * v.x + e * v.y + h * v.z, c * v.x + f * v.y + i * v.z); }
    /** up stays up */
    public boolean upright() { return e > 1 - 1e-6; }

    /** for glMultMatrix */
    public void write(java.nio.FloatBuffer m) {
        m.clear();
        m.put((float) a).put((float) d).put((float) g).put(0).put((float) b).put((float) e).put((float) h).put(0).put((float) c).put((float) f).put((float) i).put(0).put(0).put(0).put(0).put(1);
        m.flip();
    }
}

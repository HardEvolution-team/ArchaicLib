/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.rail;

import net.minecraft.util.math.*;

import java.util.*;

/** Which blocks lie below a piece of rails, some blocks to the side of its middle. */
public final class RailPaver {
    private RailPaver() {}

    /**
     * @param ahead how far before the point it begins
     * @param side  blocks to the right
     * @return the places (y = 0) and their heights; a half = a slab on top
     */
    public static Map<BlockPos, Float> below(RailGraph g, RailPoint at, double ahead, double way, double side, int dim) {
        Map<BlockPos, Float> r = new LinkedHashMap<>();
        if (at.edge == null) return r;
        RailPoint p = new RailPoint(at.a, at.b, at.edge, at.position);
        RailPoint.Choice c = (q, on, of) -> p.steer(0).choose(q, on, of);
        p.travel(g, ahead, c, null, null, null);
        p.pieces = (e, from, to) -> {
            if (e.portal() || e.from.spot.dim != dim) return;
            if (e.curve != null) bend(r, e.curve, from, to, side); else straight(r, g, e, from, to, side);
        };
        p.travel(g, way, c, null, null, null);
        return r;
    }
    private static void put(Map<BlockPos, Float> r, Vec3d v) { BlockPos p = new BlockPos(v); r.put(new BlockPos(p.getX(), 0, p.getZ()), (float) p.getY()); }
    private static double one(double d) { return MathHelper.clamp(d, -1, 1); }

    private static void straight(Map<BlockPos, Float> r, RailGraph g, RailGraph.Edge e, double from, double to, double side) {
        Vec3d d = e.to.spot.at().subtract(e.from.spot.at()), dir = new Vec3d(one(d.x), one(d.y), one(d.z)), unit = dir.normalize();
        double l = e.length();
        if (l < 1 / 8.) return;
        int steps = (int) Math.round((to - from) / dir.length());
        Vec3d start = new Vec3d(new BlockPos(e.at(g, MathHelper.clamp(from, 1 / 16., l - 1 / 16.) / l).subtract(0, d.y != 0 ? 1 : .5, 0))).add(.5, .5, .5), right = dir.crossProduct(RailMath.UP);
        boolean slanted = dir.x * dir.x + dir.z * dir.z > 1.2;
        int flip = (int) Math.signum(side);
        double k = slanted ? Math.sqrt(2) : 1;
        int now = (int) (Math.abs(side / k) * 2 + .5), next = (int) (Math.abs((side + flip) / k) * 2 + .5);
        for (int i = 0; i < steps; i++) {
            Vec3d m = start.add(dir.scale(i)), t = m.add(right.scale(flip * (now / 2)));
            if (!slanted) { put(r, t); continue; }
            if (now % 2 == 1 || next % 2 == 0) for (int s : new int[]{1, -1}) put(r, t.add(unit.scale(s).add(right.normalize().scale(flip)).scale(.5)));
            if (now % 2 == 0 || next % 2 == 1) put(r, now % 2 == 1 ? m.add(right.scale(flip * ((now + 1) / 2))) : t);
        }
    }

    private static void bend(Map<BlockPos, Float> r, Curve c, double from, double to, double side) {
        Map<BlockPos, Double> low = new LinkedHashMap<>();
        double r1 = -side - .575, r2 = -side + .575, a = from / c.length(), b = to / c.length();
        for (int i = 0; i < c.segments(); i++) {
            double t = c.t(i), u = c.t(i + 1);
            if (u < a || t > b) continue;
            Vec3d p = c.at(t).add(0, 3 / 16., 0).add(c.face(t).scale(-1.175)), q = c.at(u).add(0, 3 / 16., 0).add(c.face(u).scale(-1.175)), n = c.side(t), m = c.side(u);
            Vec3d[] v = {p.add(n.scale(r2)), q.add(m.scale(r2)), q.add(m.scale(r1)), p.add(n.scale(r1))};
            double y = (p.y + q.y) / 2, x0 = 1e9, z0 = 1e9, x1 = -1e9, z1 = -1e9;
            for (Vec3d w : v) { x0 = Math.min(x0, w.x); x1 = Math.max(x1, w.x); z0 = Math.min(z0, w.z); z1 = Math.max(z1, w.z); }
            for (int x = MathHelper.floor(x0); x <= x1; x++) for (int z = MathHelper.floor(z0); z <= z1; z++)
                if (inside(v[0], v[1], v[2], x + .5, z + .5) || inside(v[0], v[2], v[3], x + .5, z + .5)) low.merge(new BlockPos(x, 0, z), y, Math::min);
        }
        for (Map.Entry<BlockPos, Double> e : low.entrySet()) { int f = MathHelper.floor(e.getValue()); r.put(e.getKey(), f + (e.getValue() - f >= .5 ? .5f : 0)); }
    }
    private static double cross(Vec3d a, Vec3d b, double x, double z) { return (b.x - a.x) * (z - a.z) - (b.z - a.z) * (x - a.x); }
    private static boolean inside(Vec3d a, Vec3d b, Vec3d c, double x, double z) {
        double i = cross(a, b, x, z), j = cross(b, c, x, z), k = cross(c, a, x, z);
        return i >= 0 && j >= 0 && k >= 0 || i <= 0 && j <= 0 && k <= 0;
    }
}

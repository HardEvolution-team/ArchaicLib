package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import java.util.List;

/**
 * Counts how many times a conductor path wraps a core axis — the "turns" N of an emergent coil. This
 * is the whole trick behind self-forming electromagnets and transformers: nothing declares a coil;
 * a wire that happens to spiral around an iron rod simply <em>has</em> a nonzero winding number, and
 * one that runs straight past has ~0. Pure geometry, World-free, unit-testable.
 *
 * <p><b>Method.</b> Project each point of the ordered wire path onto the plane perpendicular to the
 * core axis, giving a 2-D angle θ around the axis. Walk the path summing the shortest signed angle
 * step {@code Δθ} between consecutive points (each wrapped to (−π, π] so a full loop accumulates 2π,
 * not aliasing to 0). The winding number is {@code Σ Δθ / 2π} — signed, so wrap direction (handedness)
 * comes out as the sign, and a partial wrap comes out fractional.
 */
public final class WindingNumber {

    private WindingNumber() {}

    /** A point on the conductor path in global pixel coordinates. */
    public record Point(double x, double y, double z) {}

    /**
     * Signed winding number of {@code path} around the axis through {@code (px,py,pz)} in unit
     * direction {@code (dx,dy,dz)}. Fewer than two points, or a path that never circulates, gives ~0.
     */
    public static double compute(List<Point> path,
                                 double px, double py, double pz,
                                 double dx, double dy, double dz) {
        if (path.size() < 2) return 0;

        // Build two orthonormal vectors (u, v) spanning the plane perpendicular to the axis, so a
        // path point projects to (a·u, a·v) and its angle around the axis is atan2 of those.
        double[] u = perpendicular(dx, dy, dz);
        double[] v = cross(dx, dy, dz, u[0], u[1], u[2]);

        double total = 0;
        double prevAngle = angleOf(path.get(0), px, py, pz, u, v);
        for (int i = 1; i < path.size(); i++) {
            double a = angleOf(path.get(i), px, py, pz, u, v);
            total += wrapToPi(a - prevAngle);
            prevAngle = a;
        }
        return total / (2.0 * Math.PI);
    }

    /** Angle of a point around the axis, measured in the (u, v) perpendicular plane. */
    private static double angleOf(Point p, double px, double py, double pz, double[] u, double[] v) {
        double rx = p.x() - px, ry = p.y() - py, rz = p.z() - pz;
        double a = rx * u[0] + ry * u[1] + rz * u[2];
        double b = rx * v[0] + ry * v[1] + rz * v[2];
        return Math.atan2(b, a);
    }

    /** Wrap an angle difference into (−π, π] so a step across the branch cut doesn't alias to ~0. */
    static double wrapToPi(double d) {
        while (d > Math.PI) d -= 2 * Math.PI;
        while (d <= -Math.PI) d += 2 * Math.PI;
        return d;
    }

    /** Any unit vector perpendicular to (x,y,z); picks the axis least aligned with it for stability. */
    static double[] perpendicular(double x, double y, double z) {
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        // Cross the direction with the world axis it's *least* parallel to, then normalise.
        double hx, hy, hz;
        if (ax <= ay && ax <= az) { hx = 1; hy = 0; hz = 0; }
        else if (ay <= az)        { hx = 0; hy = 1; hz = 0; }
        else                       { hx = 0; hy = 0; hz = 1; }
        double[] p = cross(x, y, z, hx, hy, hz);
        double len = Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        if (len < 1e-9) return new double[]{1, 0, 0};
        return new double[]{p[0] / len, p[1] / len, p[2] / len};
    }

    static double[] cross(double ax, double ay, double az, double bx, double by, double bz) {
        return new double[]{ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }
}

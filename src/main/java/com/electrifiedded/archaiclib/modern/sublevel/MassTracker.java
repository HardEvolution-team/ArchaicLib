package com.electrifiedded.archaiclib.modern.sublevel;

/**
 * Mass, centre of mass and inertia of a set of blocks. Only sums are kept (mass, first and second moments about the
 * origin), so a block leaves exactly as it came. A block is a homogeneous unit cube: its own inertia is m/6.
 */
final class MassTracker {
    private double mass, fx, fy, fz, xx, yy, zz, xy, xz, yz;

    /** @param x centre of the block; negative mass takes it out again */
    void add(double m, double x, double y, double z) {
        mass += m;
        fx += m * x;
        fy += m * y;
        fz += m * z;
        double own = m / 6;
        xx += own + m * (y * y + z * z);
        yy += own + m * (x * x + z * z);
        zz += own + m * (x * x + y * y);
        xy -= m * x * y;
        xz -= m * x * z;
        yz -= m * y * z;
    }

    double mass() { return mass; }

    /** a body without weight cannot be simulated */
    boolean empty() { return mass < 1e-6; }

    double[] centre() { return new double[]{fx / mass, fy / mass, fz / mass}; }

    /** 3x3 about the centre of mass, by columns */
    double[] inertia() {
        double[] c = centre();
        double x = c[0], y = c[1], z = c[2];
        double a = xx - mass * (y * y + z * z), b = yy - mass * (x * x + z * z), d = zz - mass * (x * x + y * y);
        double e = xy + mass * x * y, f = xz + mass * x * z, g = yz + mass * y * z;
        return new double[]{a, e, f, e, b, g, f, g, d};
    }
}

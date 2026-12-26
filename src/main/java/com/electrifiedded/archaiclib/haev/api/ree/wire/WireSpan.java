package com.electrifiedded.archaiclib.haev.api.ree.wire;

import net.minecraft.util.math.BlockPos;

/**
 * A free-angle wire span: a straight (optionally sagging) conductor between two anchor nodes placed
 * anywhere in 3D — in mid-air, against a block face, on a voxel wire or a device socket. Each end has
 * an exact position (block units, 1 block = 1 m) and an electrical key:
 * <ul>
 *   <li>a <b>cell key</b> ({@code CircuitAssembler.cellKey}) when the end sits on a conductor cell —
 *       it then joins that wire/socket electrically;</li>
 *   <li>a <b>free node key</b> ({@link #freeKey}) otherwise — a node that exists only where spans
 *       meet, so a node with three or more spans is a fork ("slingshot", Y-branch).</li>
 * </ul>
 *
 * <p>Electrically a span is one resistor {@code ρ(T)·L/A} with L the true catenary length. Thermally
 * it is one lumped segment of that length. Pure value.
 */
public record WireSpan(int id, long keyA, long keyB, double ax, double ay, double az,
                       double bx, double by, double bz, int material, boolean bare, double sagM) {

    /**
     * Free node keys carry bits 48–49, which a cell key can only have for a block at y ≥ 1024 —
     * never in a world — so the two key spaces cannot collide.
     */
    public static final long FREE_FLAG = 0b11L << 48;
    private static final long FREE_MASK = (1L << 48) - 1;

    public static boolean isFree(long key) { return key != Long.MIN_VALUE && (key & FREE_FLAG) == FREE_FLAG; }

    public static long freeKey(int nodeId) { return FREE_FLAG | (nodeId & 0xFFFFFFFFL); }

    public static int freeId(long key) { return (int) (key & FREE_MASK); }

    /** Span with ends at the centres of two cell keys (legacy / voxel-to-voxel). */
    public static WireSpan between(int id, long keyA, long keyB, int material, boolean bare, double sagM) {
        double[] a = centre(keyA), b = centre(keyB);
        return new WireSpan(id, keyA, keyB, a[0], a[1], a[2], b[0], b[1], b[2], material, bare, sagM);
    }

    public WireMaterial wireMaterial() { return WireMaterial.byIndex(material); }

    public WireSpan withId(int newId) {
        return new WireSpan(newId, keyA, keyB, ax, ay, az, bx, by, bz, material, bare, sagM);
    }

    public WireSpan withBare(boolean b) {
        return new WireSpan(id, keyA, keyB, ax, ay, az, bx, by, bz, material, b, sagM);
    }

    /** Global centre of a cell key in blocks: {x, y, z}. */
    public static double[] centre(long cellKey) {
        BlockPos bp = BlockPos.fromLong(cellKey >> 12);
        int c = (int) (cellKey & 0xFFF);
        return new double[]{bp.getX() + ((c & 0xF) + 0.5) / 16.0,
                bp.getY() + (((c >> 4) & 0xF) + 0.5) / 16.0,
                bp.getZ() + (((c >> 8) & 0xF) + 0.5) / 16.0};
    }

    public static BlockPos blockOf(long cellKey) { return BlockPos.fromLong(cellKey >> 12); }

    public double[] a() { return new double[]{ax, ay, az}; }

    public double[] b() { return new double[]{bx, by, bz}; }

    /** Position of the end with key {@code key}. */
    public double[] end(long key) { return key == keyA ? a() : b(); }

    /** Straight-line chord length, m. */
    public double chordM() {
        double dx = ax - bx, dy = ay - by, dz = az - bz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** True conductor length including sag (parabolic catenary approximation L·(1 + 8s²/3L²)). */
    public double lengthM() {
        double l = chordM();
        return l <= 0 ? 0 : l * (1 + 8 * sagM * sagM / (3 * l * l));
    }

    public double resistance(double tempC) { return wireMaterial().resistanceOfSegment(lengthM(), tempC); }

    /** Point at parameter t∈[0,1] along the span, sag hanging straight down (parabola). */
    public double[] pointAt(double t) { return pointAt(t, sagM); }

    /** As {@link #pointAt(double)} with an explicit sag (a softening hot wire droops more). */
    public double[] pointAt(double t, double sag) {
        double s = 4 * sag * t * (1 - t);
        return new double[]{ax + (bx - ax) * t, ay + (by - ay) * t - s, az + (bz - az) * t};
    }

    /** Block the middle of the span is in (chunk-loaded checks, ambient temperature). */
    public BlockPos midBlock() {
        double[] m = pointAt(0.5);
        return new BlockPos(Math.floor(m[0]), Math.floor(m[1]), Math.floor(m[2]));
    }

    public long other(long key) { return key == keyA ? keyB : keyA; }

    /**
     * Parameter t of the point of this span nearest to the ray {@code o + s·d} (d normalised), and the
     * distance between them: {t, distance, s}. Sampled along the sagging curve.
     */
    public double[] nearestToRay(double ox, double oy, double oz, double dx, double dy, double dz) {
        int n = Math.max(8, Math.min(96, (int) Math.ceil(lengthM() * 24)));
        double bestT = 0, bestD = Double.MAX_VALUE, bestS = 0;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double[] p = pointAt(t);
            double px = p[0] - ox, py = p[1] - oy, pz = p[2] - oz;
            double s = Math.max(0, px * dx + py * dy + pz * dz);
            double qx = px - dx * s, qy = py - dy * s, qz = pz - dz * s;
            double d = Math.sqrt(qx * qx + qy * qy + qz * qz);
            if (d < bestD) { bestD = d; bestT = t; bestS = s; }
        }
        return new double[]{bestT, bestD, bestS};
    }
}

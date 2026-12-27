package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import net.minecraft.util.EnumFacing;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Coils and the coupling between them, from the course of the wire alone. The wire is walked from one
 * branching point (or device pin, or loose end) to the next; the area that walk encloses is the coil's
 * axis and its turns. Iron is a coil's core only if it lies inside the turns, so one limb of a closed
 * frame works like a straight rod, and a coil without iron is a coil too.
 *
 * <p>Two coils are linked by the iron they share, or through the air by Neumann's double integral over
 * their real wires. Nothing here knows what a transformer, an ignition coil or an induction ring is.
 */
final class CoilFinder {
    private static final double VOX = IronMaterial.VOXEL_SIZE;
    private static final double MIN_TURNS_IRON = 0.5, MIN_TURNS_AIR = 0.85;
    /** Points of a wire used in the double integral. */
    private static final int MAX_POINTS = 192;

    private CoilFinder() {}

    /**
     * Wires between branching points, each in walking order; a closed ring is cut open at one cell.
     * {@code loose}: also wires nothing is attached to (a coil with free ends, a ring by itself).
     */
    static List<List<MagneticAssembler.Cell>> chains(List<MagneticAssembler.Cell> copper, Set<Long> pins, boolean loose) {
        Map<Long, MagneticAssembler.Cell> at = new HashMap<>();
        for (MagneticAssembler.Cell c : copper) at.put(gkey(c), c);
        Map<Long, List<MagneticAssembler.Cell>> next = new HashMap<>();
        for (MagneticAssembler.Cell c : at.values()) {
            List<MagneticAssembler.Cell> l = new ArrayList<>(2);
            for (EnumFacing f : EnumFacing.VALUES) {
                if (!c.voxel().connects(f)) continue;
                MagneticAssembler.Cell o = at.get(MagneticAssembler.gkey(c.gx() + f.getXOffset(), c.gy() + f.getYOffset(), c.gz() + f.getZOffset()));
                if (o != null && o.voxel().connects(f.getOpposite()) && c.voxel().fusesWith(o.voxel())) l.add(o);
            }
            next.put(gkey(c), l);
        }
        List<List<MagneticAssembler.Cell>> out = new ArrayList<>();
        Set<Long> inner = new HashSet<>();
        for (int pass = 0; pass < 2; pass++) {
            for (MagneticAssembler.Cell s : at.values()) {
                boolean end = pins.contains(s.key()) || next.get(gkey(s)).size() != 2;
                if (pass == 0 ? !end : end || inner.contains(gkey(s))) continue;
                for (MagneticAssembler.Cell first : next.get(gkey(s))) {
                    if (inner.contains(gkey(first))) continue;
                    List<MagneticAssembler.Cell> path = new ArrayList<>();
                    path.add(s);
                    MagneticAssembler.Cell prev = s, cur = first;
                    while (cur != s && !pins.contains(cur.key()) && next.get(gkey(cur)).size() == 2 && inner.add(gkey(cur))) {
                        path.add(cur);
                        List<MagneticAssembler.Cell> l = next.get(gkey(cur));
                        MagneticAssembler.Cell n = l.get(0) == prev ? l.get(1) : l.get(0);
                        prev = cur;
                        cur = n;
                    }
                    if (cur != s) path.add(cur);
                    if (pass == 1) inner.add(gkey(s));
                    // Always walked the same way, so a coil's current keeps its sign when the network is rebuilt.
                    if (path.get(path.size() - 1).key() < path.get(0).key()) java.util.Collections.reverse(path);
                    // A ring that returns to the junction it left is shorted by it: the wire goes on past it.
                    boolean shorted = pass == 0 && cur == s;
                    boolean free = pass == 1 || loose(s, next, pins) && loose(cur, next, pins);
                    if (path.size() >= 8 && !shorted && (loose || !free)) out.add(path);
                    if (pass == 1) break;
                }
            }
        }
        return out;
    }

    private static boolean loose(MagneticAssembler.Cell c, Map<Long, List<MagneticAssembler.Cell>> next, Set<Long> pins) {
        return !pins.contains(c.key()) && next.get(gkey(c)).size() < 2;
    }

    /** The coil a wire forms, or null. */
    static Winding coil(List<MagneticAssembler.Cell> path, Map<Long, MagneticAssembler.Cell> iron, Map<Long, Integer> coreOf,
                        Map<Integer, MagneticCore> cores, List<Long> interior) {
        int n = path.size();
        double[][] p = new double[n][];
        for (int i = 0; i < n; i++) p[i] = new double[]{path.get(i).gx(), path.get(i).gy(), path.get(i).gz()};
        double[] area = area(p, 0, n);
        double mag = Math.sqrt(dot(area, area));
        if (mag < 3) return null;
        double[] dir = {area[0] / mag, area[1] / mag, area[2] / mag};
        // A slanted sum of turns and leads: snap to the grid axis it is nearly parallel to.
        for (int a = 0; a < 3; a++) if (Math.abs(dir[a]) > 0.85) {
            double s = Math.signum(dir[a]);
            dir = new double[3];
            dir[a] = s;
        }
        // Centre and radius of the turns, leads left out.
        int from = 0, to = n;
        double[] c = mean(p, 0, n);
        double radius = 0;
        for (int it = 0; it < 4; it++) {
            double[] r = new double[to - from];
            for (int i = from; i < to; i++) r[i - from] = radial(p[i], c, dir);
            double[] sorted = r.clone();
            Arrays.sort(sorted);
            radius = sorted[sorted.length / 2];
            double lim = radius * 1.45 + 1;
            while (to - from > 8 && radial(p[from], c, dir) > lim) from++;
            while (to - from > 8 && radial(p[to - 1], c, dir) > lim) to--;
            double[] nc = {0, 0, 0};
            int m = 0;
            for (int i = from; i < to; i++) {
                if (radial(p[i], c, dir) > lim) continue;
                for (int a = 0; a < 3; a++) nc[a] += p[i][a];
                m++;
            }
            if (m == 0) return null;
            for (int a = 0; a < 3; a++) c[a] = nc[a] / m;
        }
        if (radius < 0.7) return null;
        List<WindingNumber.Point> curve = new ArrayList<>(to - from);
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (int i = from; i < to; i++) {
            curve.add(new WindingNumber.Point(p[i][0], p[i][1], p[i][2]));
            double z = along(p[i], c, dir);
            lo = Math.min(lo, z);
            hi = Math.max(hi, z);
        }
        double turns = WindingNumber.compute(curve, c[0], c[1], c[2], dir[0], dir[1], dir[2]);
        if (Math.abs(turns) < MIN_TURNS_IRON) return null;

        // Iron inside the turns.
        int coreId = -1, inside = 0;
        Set<Long> planes = new HashSet<>();
        int rr = (int) Math.ceil(radius) + 1, hz = (int) Math.ceil(hi - lo) + 1;
        int box = Math.max(rr, hz);
        if ((long) box * box * box * 8 < iron.size() * 8L + 4096) {
            for (int x = -box; x <= box; x++) for (int y = -box; y <= box; y++) for (int z = -box; z <= box; z++) {
                MagneticAssembler.Cell ic = iron.get(MagneticAssembler.gkey((int) Math.round(c[0]) + x, (int) Math.round(c[1]) + y, (int) Math.round(c[2]) + z));
                if (ic != null && within(ic, c, dir, radius, lo, hi)) {
                    inside++;
                    coreId = coreOf.get(gkey(ic));
                    planes.add(Math.round(along(new double[]{ic.gx(), ic.gy(), ic.gz()}, c, dir)));
                }
            }
        } else {
            for (MagneticAssembler.Cell ic : iron.values()) {
                if (!within(ic, c, dir, radius, lo, hi)) continue;
                inside++;
                coreId = coreOf.get(gkey(ic));
                planes.add(Math.round(along(new double[]{ic.gx(), ic.gy(), ic.gz()}, c, dir)));
            }
        }
        if (coreId < 0 && Math.abs(turns) < MIN_TURNS_AIR) return null;

        for (int i = from + 1; i < to - 1; i++) interior.add(path.get(i).key());
        double len = (hi - lo + 1) * VOX, r = radius * VOX, airS = Math.PI * r * r;
        double airL = IronMaterial.MU0 * turns * turns * airS / (len + 0.9 * r);
        double s = airS, l = len + 0.9 * r;
        if (coreId >= 0) {
            s = inside / (double) planes.size() * VOX * VOX;
            l = cores.get(coreId).volumeM3() / s;
        }
        double[][] wire = new double[to - from][];
        for (int i = from; i < to; i++) wire[i - from] = new double[]{(p[i][0] + 0.5) * VOX, (p[i][1] + 0.5) * VOX, (p[i][2] + 0.5) * VOX};
        return new Winding(coreId, turns, path.get(from).key(), path.get(to - 1).key(),
                (to - from) * CircuitAssembler.RESISTANCE_PER_VOXEL,
                new Winding.Shape(new double[]{(c[0] + 0.5) * VOX, (c[1] + 0.5) * VOX, (c[2] + 0.5) * VOX}, dir, r, len, s, l, airL, thin(wire), wire, false));
    }

    /**
     * Signed coupling factors of all coils. Same iron: the core's own factor, its sign from the way the
     * flux of one coil passes through the other. Otherwise through the air, helped by open cores.
     */
    static double[][] coupling(List<Winding> w, Map<Long, MagneticAssembler.Cell> iron) {
        int n = w.size();
        double[][] k = new double[n][n];
        for (int i = 0; i < n; i++) {
            Winding a = w.get(i);
            Map<Long, Integer> up = null, down = null;
            for (int j = i + 1; j < n; j++) {
                Winding b = w.get(j);
                double v;
                if (a.shape() == null || b.shape() == null) {
                    v = a.coreId() >= 0 && a.coreId() == b.coreId() ? IronMaterial.CORE_COUPLING * Math.signum(a.turns() * b.turns()) : 0;
                } else if (a.coreId() >= 0 && a.coreId() == b.coreId()) {
                    if (up == null) {
                        up = flood(a, iron, 1);
                        down = flood(a, iron, -1);
                    }
                    v = IronMaterial.CORE_COUPLING * fluxSign(a, b, up, down) * Math.signum(a.turns() * b.turns());
                } else {
                    v = airCoupling(a, b);
                }
                k[i][j] = k[j][i] = v;
            }
        }
        // Rounding may leave a set of factors no real set of coils could have (more energy out than in).
        while (!possible(k)) for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) k[i][j] *= 0.95;
        return k;
    }

    /** Whether the coupling matrix with ones on its diagonal is positive definite (Cholesky). */
    private static boolean possible(double[][] k) {
        int n = k.length;
        double[][] l = new double[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j <= i; j++) {
            double s = i == j ? 1 : k[i][j];
            for (int q = 0; q < j; q++) s -= l[i][q] * l[j][q];
            if (i != j) { l[i][j] = s / l[j][j]; continue; }
            if (s < 1e-4) return false;
            l[i][i] = Math.sqrt(s);
        }
        return true;
    }

    /** Whether the flux finds its way back to the coil's other end through iron. */
    static boolean closed(Winding w, Map<Long, MagneticAssembler.Cell> iron) {
        Set<Long> up = flood(w, iron, 1).keySet();
        double[] c = vox(w.shape().centre()), d = w.shape().dir();
        for (long k : up) {
            double[] p = {ungx(k), ungy(k), ungz(k)};
            double z = along(p, c, d);
            if (radial(p, c, d) < w.shape().radiusM() / VOX && z <= -1.01 && z > -2.5) return true;
        }
        return false;
    }

    static double airCoupling(Winding a, Winding b) {
        Winding.Shape x = a.shape(), y = b.shape();
        double d = dist(x.centre(), y.centre());
        if (d > 8 || x.airHenries() <= 0 || y.airHenries() <= 0) return 0;
        double m = neumann(x.wire(), y.wire());
        double k = m / Math.sqrt(x.airHenries() * y.airHenries()) * Math.sqrt(gain(a) * gain(b));
        // A linkage can grow with the iron's help but never past the whole flux.
        return IronMaterial.CORE_COUPLING * k / Math.cbrt(1 + Math.abs(k * k * k));
    }

    /** How much an open core strengthens the field outside: its permeability less the demagnetising field of its ends. */
    static double gain(Winding w) {
        if (w.coreId() < 0) return 1;
        Winding.Shape s = w.shape();
        // A closed core keeps its flux to itself: only the coil's own field gets out.
        if (s.closed()) return s.airHenries() / Magnetics.inductance(w.turns(), s.areaM2(), s.pathM(), IronMaterial.MU_R);
        double m = Math.max(1.01, s.pathM() / (2 * Math.sqrt(s.areaM2() / Math.PI)));
        double e = Math.sqrt(m * m - 1);
        double nd = m < 1.05 ? 1 / 3.0 : (m / e * Math.log(m + e) - 1) / (m * m - 1);
        return IronMaterial.MU_R / (1 + nd * (IronMaterial.MU_R - 1));
    }

    /** M = μ0/4π ∮∮ dl1·dl2 / r. */
    static double neumann(double[][] a, double[][] b) {
        double sum = 0, soft = VOX * VOX * 0.12;
        for (int i = 1; i < a.length; i++) {
            double ax = a[i][0] - a[i - 1][0], ay = a[i][1] - a[i - 1][1], az = a[i][2] - a[i - 1][2];
            double mx = (a[i][0] + a[i - 1][0]) / 2, my = (a[i][1] + a[i - 1][1]) / 2, mz = (a[i][2] + a[i - 1][2]) / 2;
            for (int j = 1; j < b.length; j++) {
                double d = ax * (b[j][0] - b[j - 1][0]) + ay * (b[j][1] - b[j - 1][1]) + az * (b[j][2] - b[j - 1][2]);
                if (d == 0) continue;
                double rx = (b[j][0] + b[j - 1][0]) / 2 - mx, ry = (b[j][1] + b[j - 1][1]) / 2 - my, rz = (b[j][2] + b[j - 1][2]) / 2 - mz;
                sum += d / Math.sqrt(rx * rx + ry * ry + rz * rz + soft);
            }
        }
        return IronMaterial.MU0 / (4 * Math.PI) * sum;
    }

    /** Steps through the iron from the end of a coil the flux leaves (side 1) or enters (-1); the coil's middle is closed. */
    private static Map<Long, Integer> flood(Winding a, Map<Long, MagneticAssembler.Cell> iron, int side) {
        Map<Long, Integer> out = new HashMap<>();
        Deque<MagneticAssembler.Cell> q = new ArrayDeque<>();
        double[] c = vox(a.shape().centre()), d = a.shape().dir();
        double r = a.shape().radiusM() / VOX;
        for (MagneticAssembler.Cell i : iron.values()) {
            double[] p = {i.gx(), i.gy(), i.gz()};
            double z = along(p, c, d) * side;
            if (radial(p, c, d) < r && z > 0 && z <= 1.01) {
                out.put(gkey(i), 0);
                q.add(i);
            }
        }
        while (!q.isEmpty()) {
            MagneticAssembler.Cell i = q.poll();
            int steps = out.get(gkey(i)) + 1;
            for (EnumFacing f : EnumFacing.VALUES) {
                long nk = MagneticAssembler.gkey(i.gx() + f.getXOffset(), i.gy() + f.getYOffset(), i.gz() + f.getZOffset());
                MagneticAssembler.Cell o = iron.get(nk);
                if (o == null || out.containsKey(nk)) continue;
                double[] p = {o.gx(), o.gy(), o.gz()};
                if (radial(p, c, d) < r && along(p, c, d) * side <= 0 && along(p, c, d) * side > -1.01) continue;
                out.put(nk, steps);
                q.add(o);
            }
        }
        return out;
    }

    private static double fluxSign(Winding a, Winding b, Map<Long, Integer> up, Map<Long, Integer> down) {
        double[] ca = vox(a.shape().centre()), da = a.shape().dir(), cb = vox(b.shape().centre()), db = b.shape().dir();
        double same = Math.signum(dot(da, db));
        // Wound over one another on the same limb.
        if (Math.abs(dot(da, db)) > 0.8 && radial(cb, ca, da) < a.shape().radiusM() / VOX
                && Math.abs(along(cb, ca, da)) < (a.shape().lengthM() + b.shape().lengthM()) / VOX / 2) return same;
        // The flux walks away from a's far end: compare both ends of b.
        double head = 0, tail = 0;
        int hn = 0, tn = 0;
        double r = b.shape().radiusM() / VOX, h = Math.max(2, b.shape().lengthM() / VOX / 2);
        Set<Long> keys = new HashSet<>(up.keySet());
        keys.addAll(down.keySet());
        for (long k : keys) {
            double[] p = {ungx(k), ungy(k), ungz(k)};
            double z = along(p, cb, db);
            if (radial(p, cb, db) >= r || Math.abs(z) > h + 0.5 || Math.abs(z) < 0.4) continue;
            Integer u = up.get(k), d = down.get(k);
            double v = u == null ? -d : d == null ? u : u - d;
            if (z > 0) { head += v; hn++; } else { tail += v; tn++; }
        }
        if (hn == 0 || tn == 0) return same == 0 ? 1 : same;
        double diff = head / hn - tail / tn;
        return diff == 0 ? 1 : Math.signum(diff);
    }

    // ---- geometry ----

    private static boolean within(MagneticAssembler.Cell i, double[] c, double[] d, double r, double lo, double hi) {
        double[] p = {i.gx(), i.gy(), i.gz()};
        double z = along(p, c, d);
        return z >= lo - 0.5 && z <= hi + 0.5 && radial(p, c, d) < r;
    }

    private static double[][] thin(double[][] p) {
        if (p.length <= MAX_POINTS) return p;
        double[][] q = new double[MAX_POINTS][];
        for (int i = 0; i < MAX_POINTS; i++) q[i] = p[(int) Math.round(i * (p.length - 1.0) / (MAX_POINTS - 1))];
        return q;
    }

    private static double[] vox(double[] m) { return new double[]{m[0] / VOX - 0.5, m[1] / VOX - 0.5, m[2] / VOX - 0.5}; }

    private static double[] area(double[][] p, int from, int to) {
        double[] s = new double[3], o = p[from];
        for (int i = from; i + 1 < to; i++) {
            double ax = p[i][0] - o[0], ay = p[i][1] - o[1], az = p[i][2] - o[2];
            double bx = p[i + 1][0] - o[0], by = p[i + 1][1] - o[1], bz = p[i + 1][2] - o[2];
            s[0] += (ay * bz - az * by) / 2;
            s[1] += (az * bx - ax * bz) / 2;
            s[2] += (ax * by - ay * bx) / 2;
        }
        return s;
    }

    private static double[] mean(double[][] p, int from, int to) {
        double[] m = new double[3];
        for (int i = from; i < to; i++) for (int a = 0; a < 3; a++) m[a] += p[i][a] / (to - from);
        return m;
    }

    private static double along(double[] p, double[] c, double[] d) {
        return (p[0] - c[0]) * d[0] + (p[1] - c[1]) * d[1] + (p[2] - c[2]) * d[2];
    }

    private static double radial(double[] p, double[] c, double[] d) {
        double z = along(p, c, d), x = p[0] - c[0], y = p[1] - c[1], w = p[2] - c[2];
        return Math.sqrt(Math.max(0, x * x + y * y + w * w - z * z));
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static long gkey(MagneticAssembler.Cell c) { return MagneticAssembler.gkey(c.gx(), c.gy(), c.gz()); }

    private static int ungx(long k) { return (int) (k << 43 >> 43); }
    private static int ungy(long k) { return (int) (k << 22 >> 43); }
    private static int ungz(long k) { return (int) (k << 1 >> 43); }
}

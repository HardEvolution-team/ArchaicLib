package com.electrifiedded.archaiclib.haev.api.climate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A sorted piecewise-linear lookup {@code x -> y}, parsed from config strings {@code "x=y"}. Inside
 * the table it interpolates linearly; outside it continues with the slope of the nearest segment
 * (so a modded biome hotter than the desert still reads hotter, not clamped).
 *
 * <p>Used for the vanilla biome temperature → °C calibration. Pure and immutable.
 */
public final class Calibration {

    private final double[] xs;
    private final double[] ys;

    public Calibration(double[] xs, double[] ys) {
        if (xs.length != ys.length || xs.length == 0) throw new IllegalArgumentException("bad table");
        for (int i = 1; i < xs.length; i++) {
            if (!(xs[i] > xs[i - 1])) throw new IllegalArgumentException("x must be strictly increasing");
        }
        this.xs = xs.clone();
        this.ys = ys.clone();
    }

    /** Parse {@code "x=y"} entries; malformed lines are skipped, the rest sorted by x. */
    public static Calibration parse(String[] entries) {
        List<double[]> pts = new ArrayList<>();
        for (String e : entries) {
            if (e == null) continue;
            String[] kv = e.trim().split("=");
            if (kv.length != 2) continue;
            try {
                pts.add(new double[]{Double.parseDouble(kv[0].trim()), Double.parseDouble(kv[1].trim())});
            } catch (NumberFormatException ignored) {}
        }
        if (pts.isEmpty()) pts.add(new double[]{0, 0});
        pts.sort((a, b) -> Double.compare(a[0], b[0]));
        List<double[]> dedup = new ArrayList<>();
        for (double[] p : pts) {
            if (dedup.isEmpty() || dedup.get(dedup.size() - 1)[0] < p[0]) dedup.add(p);
        }
        double[] xs = new double[dedup.size()], ys = new double[dedup.size()];
        for (int i = 0; i < xs.length; i++) { xs[i] = dedup.get(i)[0]; ys[i] = dedup.get(i)[1]; }
        return new Calibration(xs, ys);
    }

    public double apply(double x) {
        int n = xs.length;
        if (n == 1) return ys[0];
        if (x <= xs[0]) return ys[0] + (x - xs[0]) * slope(0);
        if (x >= xs[n - 1]) return ys[n - 1] + (x - xs[n - 1]) * slope(n - 2);
        int lo = 0, hi = n - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (xs[mid] <= x) lo = mid; else hi = mid;
        }
        double t = (x - xs[lo]) / (xs[hi] - xs[lo]);
        return ys[lo] + t * (ys[hi] - ys[lo]);
    }

    private double slope(int seg) {
        return (ys[seg + 1] - ys[seg]) / (xs[seg + 1] - xs[seg]);
    }

    public int size() { return xs.length; }

    @Override public String toString() {
        StringBuilder sb = new StringBuilder("Calibration[");
        for (int i = 0; i < xs.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(String.format(Locale.ROOT, "%.2f=%.1f", xs[i], ys[i]));
        }
        return sb.append(']').toString();
    }
}

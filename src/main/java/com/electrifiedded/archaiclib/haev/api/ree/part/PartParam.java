package com.electrifiedded.archaiclib.haev.api.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.SiFormat;

/**
 * One tunable parameter of a part: either a real-valued quantity stepped through a preferred-number
 * series (E6/E12/E24 — the values real resistors, capacitors and inductors are actually sold in), or
 * a choice between named variants (a diode model, an LED colour, a battery chemistry).
 */
public final class PartParam {

    public enum Kind { SERIES, LINEAR, CHOICE }

    /** Standard IEC 60063 preferred-number series (one decade, mantissas 1.0–9.x). */
    public static final double[] E6 = {1.0, 1.5, 2.2, 3.3, 4.7, 6.8};
    public static final double[] E12 = {1.0, 1.2, 1.5, 1.8, 2.2, 2.7, 3.3, 3.9, 4.7, 5.6, 6.8, 8.2};
    public static final double[] E24 = {1.0, 1.1, 1.2, 1.3, 1.5, 1.6, 1.8, 2.0, 2.2, 2.4, 2.7, 3.0,
            3.3, 3.6, 3.9, 4.3, 4.7, 5.1, 5.6, 6.2, 6.8, 7.5, 8.2, 9.1};
    /** One value per decade: 1, 10, 100... */
    public static final double[] DECADE = {1.0};

    private final String key;
    private final String label;
    private final Kind kind;
    private final String unit;
    private final double min, max, defaultValue;
    private final double[] series;
    private final String[] choices;

    private PartParam(String key, String label, Kind kind, String unit, double min, double max,
                      double defaultValue, double[] series, String[] choices) {
        this.key = key;
        this.label = label;
        this.kind = kind;
        this.unit = unit;
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.series = series;
        this.choices = choices;
    }

    /** A quantity stepped through {@code series} between {@code min} and {@code max}. */
    public static PartParam series(String key, String label, String unit, double[] series,
                                   double min, double max, double def) {
        return new PartParam(key, label, Kind.SERIES, unit, min, max, def, series, null);
    }

    /** A quantity stepped linearly by {@code step} (coarse = 10 steps) between min and max. */
    public static PartParam linear(String key, String label, String unit, double step,
                                   double min, double max, double def) {
        return new PartParam(key, label, Kind.LINEAR, unit, min, max, def, new double[]{step}, null);
    }

    /** A choice between named variants; the stored value is the index. */
    public static PartParam choice(String key, String label, int def, String... choices) {
        return new PartParam(key, label, Kind.CHOICE, "", 0, choices.length - 1, def, null, choices);
    }

    public String key() { return key; }
    public String label() { return label; }
    public Kind kind() { return kind; }
    public String unit() { return unit; }
    public double defaultValue() { return defaultValue; }
    public double min() { return min; }
    public double max() { return max; }
    public String[] choices() { return choices; }

    /** Clamp/snap a stored value into this parameter's domain. */
    public double sanitize(double v) {
        if (!Double.isFinite(v)) return defaultValue;
        if (kind == Kind.CHOICE) return Math.max(0, Math.min(choices.length - 1, Math.round(v)));
        return Math.max(min, Math.min(max, v));
    }

    /**
     * Step the value. {@code coarse} jumps a whole decade (×10 / ÷10) for SERIES or wraps a CHOICE;
     * otherwise it moves to the next/previous value of the preferred series.
     */
    public double step(double value, int dir, boolean coarse) {
        if (kind == Kind.CHOICE) {
            int n = choices.length;
            int i = (int) Math.round(value);
            return ((i + dir) % n + n) % n;
        }
        if (kind == Kind.LINEAR) return sanitize(value + dir * series[0] * (coarse ? 10 : 1));
        if (value <= 0) return sanitize(dir > 0 ? Math.max(min, 1e-12) : value);
        if (coarse) return sanitize(dir > 0 ? value * 10 : value / 10);
        // Snap to the series: find this value's index in the infinite series, then move by one.
        double decade = Math.floor(Math.log10(value) + 1e-9);
        double mant = value / Math.pow(10, decade);
        int idx = 0;
        double bestErr = Double.MAX_VALUE;
        for (int i = 0; i < series.length; i++) {
            double err = Math.abs(Math.log(series[i] / mant));
            if (err < bestErr) { bestErr = err; idx = i; }
        }
        idx += dir;
        if (idx >= series.length) { idx = 0; decade += 1; }
        if (idx < 0) { idx = series.length - 1; decade -= 1; }
        return sanitize(series[idx] * Math.pow(10, decade));
    }

    public String format(double value) {
        if (kind == Kind.CHOICE) return choices[(int) sanitize(value)];
        return SiFormat.format(value, unit);
    }
}

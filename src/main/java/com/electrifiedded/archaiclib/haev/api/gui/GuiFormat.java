package com.electrifiedded.archaiclib.haev.api.gui;

import java.util.Locale;

/** Number/time formatting helpers for GUI labels and tooltips. Pure functions, side-safe. */
public final class GuiFormat {

    private static final String[] SI = {"", "k", "M", "G", "T", "P", "E", "Z", "Y"};

    private GuiFormat() {}

    /** Compact SI form: {@code 950 -> "950"}, {@code 12_345 -> "12.3k"}, {@code 4.2e9 -> "4.20G"}. */
    public static String si(double v) {
        if (Double.isNaN(v)) return "NaN";
        if (Double.isInfinite(v)) return v > 0 ? "∞" : "-∞";
        double a = Math.abs(v);
        if (a < 1000) return a == Math.rint(a) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
        int e = 0;
        while (a >= 1000 && e < SI.length - 1) {
            a /= 1000;
            e++;
        }
        if (a >= 1000) return String.format(Locale.ROOT, "%.2e", v); // beyond yotta
        String num = a >= 100 ? String.format(Locale.ROOT, "%.0f", a)
                : a >= 10 ? String.format(Locale.ROOT, "%.1f", a)
                : String.format(Locale.ROOT, "%.2f", a);
        return (v < 0 ? "-" : "") + num + SI[e];
    }

    /** Digit grouping with thin spaces: {@code 1234567 -> "1 234 567"}. */
    public static String group(long v) {
        String s = Long.toString(Math.abs(v));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) b.append(' ');
            b.append(s.charAt(i));
        }
        return (v < 0 ? "-" : "") + b;
    }

    /** {@code 0.4567 -> "45.7%"}. */
    public static String percent(double fraction) {
        double p = Math.max(0, Math.min(1, fraction)) * 100;
        return (p == Math.rint(p) ? String.valueOf((int) p) : String.format(Locale.ROOT, "%.1f", p)) + "%";
    }

    /** Ticks as a clock: {@code 90 -> "4.5s"}, {@code 1300 -> "1:05"}, {@code 80000 -> "1:06:40"}. */
    public static String ticks(long ticks) {
        if (ticks < 0) ticks = 0;
        if (ticks < 20 * 60) {
            double s = ticks / 20.0;
            return (s == Math.rint(s) ? String.valueOf((long) s) : String.format(Locale.ROOT, "%.1f", s)) + "s";
        }
        long secs = ticks / 20;
        long h = secs / 3600, m = (secs % 3600) / 60, s = secs % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) : String.format(Locale.ROOT, "%d:%02d", m, s);
    }

    /** {@code "12.3k / 40.0k EU (30.8%)"}. */
    public static String stored(double stored, double capacity, String unit) {
        String u = unit == null || unit.isEmpty() ? "" : " " + unit;
        return si(stored) + " / " + si(capacity) + u + " (" + percent(capacity <= 0 ? 0 : stored / capacity) + ")";
    }
}

package com.electrifiedded.archaiclib.haev.api.ree;

import java.util.Locale;

/** Engineering-notation formatting with SI prefixes: {@code 0.0105, "A"} → {@code "10.5 mA"}. */
public final class SiFormat {

    private static final String[] PREFIX = {"p", "n", "µ", "m", "", "k", "M", "G"};

    private SiFormat() {}

    public static String format(double value, String unit) {
        return format(value, unit, 3);
    }

    public static String format(double value, String unit, int significant) {
        if (!Double.isFinite(value)) return "— " + unit;
        double abs = Math.abs(value);
        if (abs < 1e-12) return "0 " + unit;
        int exp3 = (int) Math.floor(Math.log10(abs) / 3.0);
        exp3 = Math.max(-4, Math.min(3, exp3));
        double scaled = value / Math.pow(1000, exp3);
        double rounded = round(scaled, significant);
        if (Math.abs(rounded) >= 1000 && exp3 < 3) {
            exp3++;
            scaled /= 1000;
            rounded = round(scaled, significant);
        }
        int digits = Math.max(0, significant - 1 - (int) Math.floor(Math.log10(Math.max(1e-300, Math.abs(rounded)))));
        return String.format(Locale.ROOT, "%." + digits + "f", rounded) + " " + PREFIX[exp3 + 4] + unit;
    }

    private static double round(double v, int significant) {
        if (v == 0) return 0;
        int mag = (int) Math.floor(Math.log10(Math.abs(v)));
        double f = Math.pow(10, significant - 1 - mag);
        return Math.round(v * f) / f;
    }
}

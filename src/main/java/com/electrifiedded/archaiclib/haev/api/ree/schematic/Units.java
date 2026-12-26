package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.google.gson.JsonElement;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses physical quantities written the way engineers write them: a bare number (SI base unit), or a
 * string with an optional SI prefix and unit — {@code "4.7k"}, {@code "4.7 kΩ"}, {@code "100uF"},
 * {@code "100 µF"}, {@code "100kV"}, {@code "20mA"}, {@code "50Hz"}, {@code "3Ah"}, {@code "15Wh"},
 * {@code "40kJ"}, {@code "90deg"}, {@code "80%"}. Case matters only where it must: {@code M} is mega,
 * {@code m} is milli.
 *
 * <p>No value is ever clamped or "corrected" here — a schematic file is authoritative.
 */
public final class Units {

    private static final Pattern NUM = Pattern.compile(
            "^\\s*([+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)\\s*([pnuµmkMGT]?)\\s*([A-Za-zΩ°%/]*)\\s*$");

    private Units() {}

    /** A quantity kind: accepted unit spellings and their factor to the SI base unit. */
    public enum Kind {
        OHM("Ω", "ohm", "ohms", "R", "Ω"),
        FARAD("F", "F"),
        HENRY("H", "H"),
        VOLT("V", "V"),
        AMP("A", "A"),
        WATT("W", "W"),
        HERTZ("Hz", "Hz"),
        SECOND("s", "s", "sec"),
        /** Energy: J, or Wh (×3600). */
        JOULE("J", "J"),
        /** Charge: Ah (×3600 C), or C. */
        AMP_HOUR("Ah", "Ah"),
        CELSIUS("°C", "C", "°C", "degC"),
        KELVIN_PER_WATT("K/W", "K/W", "C/W"),
        JOULE_PER_KELVIN("J/K", "J/K"),
        /** Plain number, or a percentage ("80%" → 0.8). */
        RATIO("", ""),
        /** Angle in degrees (default) or rad → returned in radians. */
        ANGLE("deg", "deg", "°");

        final String display;
        final String[] aliases;

        Kind(String display, String... aliases) {
            this.display = display;
            this.aliases = aliases;
        }
    }

    public static double parse(JsonElement el, Kind kind, String where) {
        if (el == null || el.isJsonNull()) throw new SchematicException(where + ": missing value");
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            double v = el.getAsDouble();
            return kind == Kind.ANGLE ? Math.toRadians(v) : v;
        }
        if (!el.isJsonPrimitive()) throw new SchematicException(where + ": expected a number or a string like \"4.7k\"");
        return parse(el.getAsString(), kind, where);
    }

    public static double parse(String text, Kind kind, String where) {
        Matcher m = NUM.matcher(text);
        if (!m.matches()) throw new SchematicException(where + ": can't read \"" + text + "\" as " + describe(kind));
        double v = Double.parseDouble(m.group(1));
        String prefix = m.group(2);
        String unit = m.group(3);

        // "1m" with no unit, "3F" with unit — but a lone "F"/"H"/"A"… after a number could also be
        // read as a prefix-less unit; the regex already took prefix first, so fix up the case where
        // the "prefix" was really the unit's first letter (e.g. "2mH" ok, but "5m" means milli).
        v *= prefixFactor(prefix);

        if (!unit.isEmpty()) {
            double f = unitFactor(unit, kind);
            if (Double.isNaN(f)) {
                throw new SchematicException(where + ": unit \"" + unit + "\" doesn't fit " + describe(kind));
            }
            v *= f;
        } else if (kind == Kind.ANGLE) {
            v = Math.toRadians(v);
        }
        if (!Double.isFinite(v)) throw new SchematicException(where + ": value is not finite");
        return v;
    }

    private static double prefixFactor(String p) {
        return switch (p) {
            case "p" -> 1e-12;
            case "n" -> 1e-9;
            case "u", "µ" -> 1e-6;
            case "m" -> 1e-3;
            case "k" -> 1e3;
            case "M" -> 1e6;
            case "G" -> 1e9;
            case "T" -> 1e12;
            default -> 1;
        };
    }

    /** Factor for {@code unit} under {@code kind}, or NaN if it doesn't belong. */
    private static double unitFactor(String unit, Kind kind) {
        switch (kind) {
            case JOULE -> {
                if (unit.equals("J")) return 1;
                if (unit.equals("Wh")) return 3600;
                return Double.NaN;
            }
            case AMP_HOUR -> {
                if (unit.equals("Ah")) return 1;
                if (unit.equals("C")) return 1.0 / 3600;
                return Double.NaN;
            }
            case RATIO -> {
                return unit.equals("%") ? 0.01 : Double.NaN;
            }
            case ANGLE -> {
                if (unit.equals("rad")) return 1;
                if (unit.equals("deg") || unit.equals("°")) return Math.PI / 180;
                return Double.NaN;
            }
            default -> {
                for (String a : kind.aliases) if (a.equalsIgnoreCase(unit)) return 1;
                return Double.NaN;
            }
        }
    }

    private static String describe(Kind kind) {
        return kind.display.isEmpty() ? "a number" : "a quantity in " + kind.display;
    }

    /** Human form of a parsed value (for error messages / tooltips). */
    public static String show(double v, Kind kind) {
        return String.format(Locale.ROOT, "%g %s", v, kind.display);
    }
}

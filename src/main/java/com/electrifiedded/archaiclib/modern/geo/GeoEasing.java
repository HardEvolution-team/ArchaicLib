package com.electrifiedded.archaiclib.modern.geo;

import java.util.Locale;

/** GeckoLib 4 EasingType set (the "easing" key of Blockbench/GeckoLib keyframes). Maps t in 0..1 to 0..1. */
public enum GeoEasing {
    LINEAR, STEP, CATMULLROM,
    IN_SINE, OUT_SINE, IN_OUT_SINE,
    IN_QUAD, OUT_QUAD, IN_OUT_QUAD,
    IN_CUBIC, OUT_CUBIC, IN_OUT_CUBIC,
    IN_QUART, OUT_QUART, IN_OUT_QUART,
    IN_QUINT, OUT_QUINT, IN_OUT_QUINT,
    IN_EXPO, OUT_EXPO, IN_OUT_EXPO,
    IN_CIRC, OUT_CIRC, IN_OUT_CIRC,
    IN_BACK, OUT_BACK, IN_OUT_BACK,
    IN_ELASTIC, OUT_ELASTIC, IN_OUT_ELASTIC,
    IN_BOUNCE, OUT_BOUNCE, IN_OUT_BOUNCE;

    public static GeoEasing parse(String s) {
        if (s == null) return LINEAR;
        String n = s.trim().toLowerCase(Locale.ROOT);
        switch (n) {
            case "linear": return LINEAR;
            case "step": return STEP;
            case "catmullrom": return CATMULLROM;
        }
        if (n.startsWith("ease")) n = n.substring(4);
        String kind; GeoEasing[] fam;
        String[] names = {"sine", "quad", "cubic", "quart", "quint", "expo", "circ", "back", "elastic", "bounce"};
        for (int k = 0; k < names.length; k++) {
            if (n.endsWith(names[k])) {
                kind = n.substring(0, n.length() - names[k].length());
                int base = IN_SINE.ordinal() + k * 3;
                GeoEasing[] v = values();
                if (kind.equals("in")) return v[base];
                if (kind.equals("out")) return v[base + 1];
                if (kind.equals("inout")) return v[base + 2];
            }
        }
        return LINEAR;
    }

    /** arg = easingArgs[0] (back overshoot / elastic bounciness / bounce), NaN = default */
    public double apply(double t, double arg) {
        t = Math.max(0, Math.min(1, t));
        switch (this) {
            case LINEAR: case CATMULLROM: return t;
            case STEP: return t < 1 ? 0 : 1;
            case IN_SINE: return 1 - Math.cos(t * Math.PI / 2);
            case OUT_SINE: return Math.sin(t * Math.PI / 2);
            case IN_OUT_SINE: return -(Math.cos(Math.PI * t) - 1) / 2;
            case IN_QUAD: return t * t;
            case OUT_QUAD: return 1 - (1 - t) * (1 - t);
            case IN_OUT_QUAD: return t < .5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
            case IN_CUBIC: return t * t * t;
            case OUT_CUBIC: return 1 - Math.pow(1 - t, 3);
            case IN_OUT_CUBIC: return t < .5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
            case IN_QUART: return Math.pow(t, 4);
            case OUT_QUART: return 1 - Math.pow(1 - t, 4);
            case IN_OUT_QUART: return t < .5 ? 8 * Math.pow(t, 4) : 1 - Math.pow(-2 * t + 2, 4) / 2;
            case IN_QUINT: return Math.pow(t, 5);
            case OUT_QUINT: return 1 - Math.pow(1 - t, 5);
            case IN_OUT_QUINT: return t < .5 ? 16 * Math.pow(t, 5) : 1 - Math.pow(-2 * t + 2, 5) / 2;
            case IN_EXPO: return t == 0 ? 0 : Math.pow(2, 10 * t - 10);
            case OUT_EXPO: return t == 1 ? 1 : 1 - Math.pow(2, -10 * t);
            case IN_OUT_EXPO: return t == 0 ? 0 : t == 1 ? 1 : t < .5 ? Math.pow(2, 20 * t - 10) / 2 : (2 - Math.pow(2, -20 * t + 10)) / 2;
            case IN_CIRC: return 1 - Math.sqrt(1 - t * t);
            case OUT_CIRC: return Math.sqrt(1 - Math.pow(t - 1, 2));
            case IN_OUT_CIRC: return t < .5 ? (1 - Math.sqrt(1 - Math.pow(2 * t, 2))) / 2 : (Math.sqrt(1 - Math.pow(-2 * t + 2, 2)) + 1) / 2;
            case IN_BACK: { double c = Double.isNaN(arg) ? 1.70158 : arg; return (c + 1) * t * t * t - c * t * t; }
            case OUT_BACK: { double c = Double.isNaN(arg) ? 1.70158 : arg; double u = t - 1; return 1 + (c + 1) * u * u * u + c * u * u; }
            case IN_OUT_BACK: {
                double c = (Double.isNaN(arg) ? 1.70158 : arg) * 1.525;
                return t < .5 ? (Math.pow(2 * t, 2) * ((c + 1) * 2 * t - c)) / 2 : (Math.pow(2 * t - 2, 2) * ((c + 1) * (t * 2 - 2) + c) + 2) / 2;
            }
            case IN_ELASTIC: return 1 - OUT_ELASTIC.apply(1 - t, arg);
            case OUT_ELASTIC: {
                if (t == 0 || t == 1) return t;
                double b = Double.isNaN(arg) ? 1 : arg;
                double c = (2 * Math.PI) / 3;
                return Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * c / Math.max(0.1, b)) + 1;
            }
            case IN_OUT_ELASTIC: return t < .5 ? IN_ELASTIC.apply(t * 2, arg) / 2 : OUT_ELASTIC.apply(t * 2 - 1, arg) / 2 + .5;
            case IN_BOUNCE: return 1 - OUT_BOUNCE.apply(1 - t, arg);
            case OUT_BOUNCE: {
                double n = 7.5625, d = 2.75;
                if (t < 1 / d) return n * t * t;
                if (t < 2 / d) { t -= 1.5 / d; return n * t * t + .75; }
                if (t < 2.5 / d) { t -= 2.25 / d; return n * t * t + .9375; }
                t -= 2.625 / d; return n * t * t + .984375;
            }
            case IN_OUT_BOUNCE: return t < .5 ? (1 - OUT_BOUNCE.apply(1 - 2 * t, arg)) / 2 : (1 + OUT_BOUNCE.apply(2 * t - 1, arg)) / 2;
            default: return t;
        }
    }

    /** Catmull-Rom between p1 and p2 with neighbours p0, p3. */
    public static double catmull(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t, t3 = t2 * t;
        return 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }
}

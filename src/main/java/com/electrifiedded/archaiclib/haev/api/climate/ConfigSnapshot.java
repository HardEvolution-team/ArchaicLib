package com.electrifiedded.archaiclib.haev.api.climate;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A flat {@code "path" → "value"} copy of a Forge {@code @Config} class tree — every public static
 * field of the root and every public field of its nested category objects ({@code boolean, int,
 * double, String, String[], double[], int[]}). Used to push the server's authoritative
 * {@link ClimateConfig} to clients and to restore the client's own values on disconnect.
 *
 * <p>Pure reflection, no Minecraft: unknown or malformed keys are ignored on {@link #apply}, so
 * client and server of slightly different versions still interoperate.
 */
public final class ConfigSnapshot {

    /** Separates array elements; the unit separator never appears in config text. */
    private static final char SEP = '\u001f';

    private ConfigSnapshot() {}

    /** Capture the current values of {@code root}'s static config tree. */
    public static Map<String, String> capture(Class<?> root) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Field f : root.getFields()) {
            if (!Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) continue;
            try {
                Object v = f.get(null);
                if (isLeaf(f.getType())) {
                    out.put(f.getName(), encode(v));
                } else if (v != null) {
                    for (Field g : v.getClass().getFields()) {
                        if (Modifier.isStatic(g.getModifiers()) || Modifier.isFinal(g.getModifiers())) continue;
                        if (isLeaf(g.getType())) out.put(f.getName() + "." + g.getName(), encode(g.get(v)));
                    }
                }
            } catch (IllegalAccessException ignored) {}
        }
        return out;
    }

    /** Write {@code values} back into {@code root}'s tree. Returns the number of fields set. */
    public static int apply(Class<?> root, Map<String, String> values) {
        int n = 0;
        for (Map.Entry<String, String> e : values.entrySet()) {
            String key = e.getKey();
            int dot = key.indexOf('.');
            try {
                if (dot < 0) {
                    Field f = root.getField(key);
                    if (!Modifier.isStatic(f.getModifiers()) || !isLeaf(f.getType())) continue;
                    f.set(null, decode(f.getType(), e.getValue()));
                } else {
                    Object cat = root.getField(key.substring(0, dot)).get(null);
                    if (cat == null) continue;
                    Field g = cat.getClass().getField(key.substring(dot + 1));
                    if (Modifier.isStatic(g.getModifiers()) || !isLeaf(g.getType())) continue;
                    g.set(cat, decode(g.getType(), e.getValue()));
                }
                n++;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // version skew or bad value: keep the local one
            }
        }
        return n;
    }

    private static boolean isLeaf(Class<?> t) {
        return t == boolean.class || t == int.class || t == double.class || t == float.class
                || t == long.class || t == String.class || t == String[].class
                || t == double[].class || t == int[].class;
    }

    static String encode(Object v) {
        if (v == null) return "";
        if (v instanceof String[] a) return String.join(String.valueOf(SEP), a);
        if (v instanceof double[] a) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.length; i++) { if (i > 0) sb.append(SEP); sb.append(a[i]); }
            return sb.toString();
        }
        if (v instanceof int[] a) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.length; i++) { if (i > 0) sb.append(SEP); sb.append(a[i]); }
            return sb.toString();
        }
        return String.valueOf(v);
    }

    static Object decode(Class<?> t, String s) {
        if (t == boolean.class) return Boolean.parseBoolean(s);
        if (t == int.class) return Integer.parseInt(s);
        if (t == double.class) return Double.parseDouble(s);
        if (t == float.class) return Float.parseFloat(s);
        if (t == long.class) return Long.parseLong(s);
        if (t == String.class) return s;
        String[] parts = s.isEmpty() ? new String[0] : s.split(String.valueOf(SEP), -1);
        if (t == String[].class) return parts;
        if (t == double[].class) return Arrays.stream(parts).mapToDouble(Double::parseDouble).toArray();
        if (t == int[].class) return Arrays.stream(parts).mapToInt(Integer::parseInt).toArray();
        throw new IllegalArgumentException(t.getName());
    }
}

package com.electrifiedded.archaiclib.modern.geo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One animation of a Bedrock/GeckoLib ".animation.json". Values are stored the way GeckoLib applies them:
 * rotation keyframes in radians with X and Y negated, position in pixels (X mirrored at render), scale as-is.
 */
public final class GeoAnimation {
    public enum Loop { PLAY_ONCE, LOOP, HOLD_ON_LAST_FRAME }

    public final String name;
    public final double length;          // seconds
    public final Loop loop;
    public final BoneTracks[] bones;

    /** channel: 0 = rotation, 1 = position, 2 = scale */
    public static final class BoneTracks {
        public final String bone;
        public final Track[] channels = new Track[3];
        BoneTracks(String bone) { this.bone = bone; }
    }

    public static final class Keyframe {
        final double time;
        final Molang.Expr[] pre, post;
        final GeoEasing easing;
        final double easingArg;
        Keyframe(double time, Molang.Expr[] pre, Molang.Expr[] post, GeoEasing easing, double easingArg) {
            this.time = time; this.pre = pre; this.post = post; this.easing = easing; this.easingArg = easingArg;
        }
    }

    public static final class Track {
        final Keyframe[] frames;
        final int channel;
        Track(Keyframe[] frames, int channel) { this.frames = frames; this.channel = channel; }

        /** writes x,y,z at time t (seconds) to out[off..off+2] */
        public void sample(double t, Molang.Context ctx, float[] out, int off) {
            Keyframe[] k = frames;
            if (k.length == 1 || t <= k[0].time) { write(k[0].pre, ctx, out, off); return; }
            Keyframe last = k[k.length - 1];
            if (t >= last.time) { write(last.post, ctx, out, off); return; }
            int i = 1;
            while (i < k.length && k[i].time < t) i++;
            Keyframe a = k[i - 1], b = k[i];
            double span = b.time - a.time;
            double f = span <= 0 ? 1 : (t - a.time) / span;
            GeoEasing e = b.easing;
            for (int ax = 0; ax < 3; ax++) {
                double va = a.post[ax].eval(ctx), vb = b.pre[ax].eval(ctx), v;
                if (e == GeoEasing.CATMULLROM) {
                    double p0 = i >= 2 ? k[i - 2].post[ax].eval(ctx) : va;
                    double p3 = i + 1 < k.length ? k[i + 1].pre[ax].eval(ctx) : vb;
                    v = GeoEasing.catmull(p0, va, vb, p3, f);
                } else if (e == GeoEasing.STEP) {
                    v = va;
                } else {
                    v = va + (vb - va) * e.apply(f, b.easingArg);
                }
                out[off + ax] = conv(v, ax);
            }
        }

        private void write(Molang.Expr[] v, Molang.Context ctx, float[] out, int off) {
            for (int ax = 0; ax < 3; ax++) out[off + ax] = conv(v[ax].eval(ctx), ax);
        }

        private float conv(double v, int ax) {
            if (channel == 0) return (float) Math.toRadians(ax < 2 ? -v : v);
            return (float) v;
        }
    }

    private GeoAnimation(String name, double length, Loop loop, BoneTracks[] bones) {
        this.name = name; this.length = length; this.loop = loop; this.bones = bones;
    }

    private final Map<GeoModel, int[]> boneMap = Collections.synchronizedMap(new IdentityHashMap<>());

    /** index into model.bones for each entry of {@link #bones} (-1 = bone missing) */
    public int[] boneIndices(GeoModel model) {
        return boneMap.computeIfAbsent(model, m -> {
            int[] r = new int[bones.length];
            for (int i = 0; i < bones.length; i++) r[i] = m.boneIndex(bones[i].bone);
            return r;
        });
    }

    // ------------------------------------------------------------------ parsing

    public static Map<String, GeoAnimation> parseFile(String json) {
        JsonObject root = new JsonParser().parse(json).getAsJsonObject();
        Map<String, GeoAnimation> out = new LinkedHashMap<>();
        if (!root.has("animations")) return out;
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("animations").entrySet()) {
            try { out.put(e.getKey(), parse(e.getKey(), e.getValue().getAsJsonObject())); }
            catch (RuntimeException ex) {
                com.electrifiedded.archaiclib.ExampleMod.LOGGER.warn("GeoAnimation: skipping broken animation {}: {}", e.getKey(), ex.toString());
            }
        }
        return out;
    }

    static GeoAnimation parse(String name, JsonObject a) {
        Loop loop = Loop.PLAY_ONCE;
        if (a.has("loop")) {
            JsonPrimitive l = a.getAsJsonPrimitive("loop");
            if (l.isBoolean()) loop = l.getAsBoolean() ? Loop.LOOP : Loop.PLAY_ONCE;
            else {
                String s = l.getAsString().toLowerCase(Locale.ROOT);
                loop = s.equals("hold_on_last_frame") ? Loop.HOLD_ON_LAST_FRAME : s.equals("true") || s.equals("loop") ? Loop.LOOP : Loop.PLAY_ONCE;
            }
        }
        double maxTime = 0;
        List<BoneTracks> list = new ArrayList<>();
        if (a.has("bones")) {
            for (Map.Entry<String, JsonElement> be : a.getAsJsonObject("bones").entrySet()) {
                if (!be.getValue().isJsonObject()) continue;
                BoneTracks bt = new BoneTracks(be.getKey());
                JsonObject bo = be.getValue().getAsJsonObject();
                String[] chn = {"rotation", "position", "scale"};
                for (int c = 0; c < 3; c++) {
                    if (!bo.has(chn[c])) continue;
                    Track t = track(bo.get(chn[c]), c);
                    if (t == null) continue;
                    bt.channels[c] = t;
                    maxTime = Math.max(maxTime, t.frames[t.frames.length - 1].time);
                }
                list.add(bt);
            }
        }
        double len = a.has("animation_length") ? a.get("animation_length").getAsDouble() : maxTime;
        return new GeoAnimation(name, len, loop, list.toArray(new BoneTracks[0]));
    }

    private static Track track(JsonElement el, int channel) {
        double def = channel == 2 ? 1 : 0;
        List<Keyframe> frames = new ArrayList<>();
        if (el.isJsonArray() || el.isJsonPrimitive()) {
            Molang.Expr[] v = vector(el, def);
            frames.add(new Keyframe(0, v, v, GeoEasing.LINEAR, Double.NaN));
        } else if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            if (o.has("vector")) {
                Molang.Expr[] v = vector(o.get("vector"), def);
                frames.add(new Keyframe(0, v, v, GeoEasing.LINEAR, Double.NaN));
            } else {
                for (Map.Entry<String, JsonElement> k : o.entrySet()) {
                    double time;
                    try { time = Double.parseDouble(k.getKey()); } catch (NumberFormatException ex) { continue; }
                    JsonElement kv = k.getValue();
                    Molang.Expr[] pre, post;
                    GeoEasing easing = GeoEasing.LINEAR;
                    double arg = Double.NaN;
                    if (kv.isJsonObject()) {
                        JsonObject ko = kv.getAsJsonObject();
                        Molang.Expr[] vec = ko.has("vector") ? vector(ko.get("vector"), def) : null;
                        pre = ko.has("pre") ? vector(ko.get("pre"), def) : vec;
                        post = ko.has("post") ? vector(ko.get("post"), def) : vec;
                        if (pre == null) pre = post;
                        if (post == null) post = pre;
                        if (pre == null) continue;
                        if (ko.has("easing")) easing = GeoEasing.parse(ko.get("easing").getAsString());
                        if (ko.has("lerp_mode") && "catmullrom".equalsIgnoreCase(ko.get("lerp_mode").getAsString())) easing = GeoEasing.CATMULLROM;
                        if (ko.has("easingArgs")) {
                            JsonArray ea = ko.getAsJsonArray("easingArgs");
                            if (ea.size() > 0) arg = ea.get(0).getAsDouble();
                        }
                    } else {
                        pre = post = vector(kv, def);
                    }
                    frames.add(new Keyframe(time, pre, post, easing, arg));
                }
                frames.sort((x, y) -> Double.compare(x.time, y.time));
            }
        }
        if (frames.isEmpty()) return null;
        return new Track(frames.toArray(new Keyframe[0]), channel);
    }

    private static Molang.Expr[] vector(JsonElement el, double def) {
        Molang.Expr[] v = new Molang.Expr[3];
        if (el.isJsonArray()) {
            JsonArray a = el.getAsJsonArray();
            for (int i = 0; i < 3; i++) v[i] = i < a.size() ? expr(a.get(i)) : Molang.constant(def);
        } else {
            Molang.Expr e = expr(el);
            v[0] = v[1] = v[2] = e;
        }
        return v;
    }

    private static Molang.Expr expr(JsonElement e) {
        if (e == null || e.isJsonNull()) return Molang.ZERO;
        JsonPrimitive p = e.getAsJsonPrimitive();
        if (p.isNumber()) return Molang.constant(p.getAsDouble());
        if (p.isBoolean()) return Molang.constant(p.getAsBoolean() ? 1 : 0);
        return Molang.compile(p.getAsString());
    }
}

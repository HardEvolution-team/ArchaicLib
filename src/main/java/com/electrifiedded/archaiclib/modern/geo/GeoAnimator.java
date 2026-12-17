package com.electrifiedded.archaiclib.modern.geo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * GeckoLib-style animation controllers, declared once per entity type and evaluated per instance.
 * <pre>
 * GeoAnimator&lt;EntityMan&gt; ANIM = new GeoAnimator&lt;EntityMan&gt;()
 *     .controller("movement", 4, (e, c) -&gt; e.isMoving() ? Request.loop("walk") : Request.loop("idle"))
 *     .controller("procedure", 4, (e, c) -&gt; e.oneShot(c));
 * </pre>
 * Later controllers overwrite the channels earlier ones set (like GeckoLib). Switching animation, stopping
 * (request null) and finishing a play-once blend over the controller's transition ticks.
 * No GL here: works on any side, the renderer just feeds it a time.
 */
public final class GeoAnimator<T> {

    /** what a controller wants to play this frame */
    public static final class Request {
        public final String name;
        public final GeoAnimation.Loop mode; // null = as declared in the json
        private Request(String name, GeoAnimation.Loop mode) { this.name = name; this.mode = mode; }
        public static Request loop(String name) { return new Request(name, GeoAnimation.Loop.LOOP); }
        /** GeckoLib thenPlay: loop mode of the animation file */
        public static Request play(String name) { return new Request(name, null); }
        public static Request once(String name) { return new Request(name, GeoAnimation.Loop.PLAY_ONCE); }
        public static Request hold(String name) { return new Request(name, GeoAnimation.Loop.HOLD_ON_LAST_FRAME); }
        boolean same(Request o) { return o != null && name.equals(o.name) && mode == o.mode; }
    }

    public interface Predicate<T> { Request get(T entity, Controller controller); }

    /** optional code-side tweak after animation (head look, hiding bones...) */
    public interface PoseHook<T> { void apply(T entity, GeoModel model, Pose pose, float partialTicks); }

    private static final class Spec<T> {
        final String name; final int transitionTicks; final Predicate<T> fn;
        Spec(String n, int t, Predicate<T> f) { name = n; transitionTicks = t; fn = f; }
    }

    private final List<Spec<T>> specs = new ArrayList<>();
    private final List<PoseHook<T>> hooks = new ArrayList<>();
    private final Map<T, Controller[]> states = new WeakHashMap<>();

    public GeoAnimator<T> controller(String name, int transitionTicks, Predicate<T> fn) {
        specs.add(new Spec<>(name, transitionTicks, fn));
        return this;
    }

    public GeoAnimator<T> hook(PoseHook<T> hook) { hooks.add(hook); return this; }

    /** per-instance controller state; also lets the entity ask "is my one-shot done?" */
    public static final class Controller {
        public final String name;
        Request current;
        GeoAnimation anim;
        double start, transStart = -1e9, transLen;
        boolean finished;
        float[] last = new float[0], from = new float[0];
        boolean[] lastMask = new boolean[0], fromMask = new boolean[0];
        boolean restart;

        Controller(String name) { this.name = name; }
        public String currentName() { return current == null ? null : current.name; }
        /** play-once animation reached its end (stays true until another animation starts) */
        public boolean finished() { return finished; }
        /** restart the current animation from the beginning next frame */
        public void forceReset() { restart = true; }
    }

    public Controller[] state(T entity) {
        synchronized (states) {
            return states.computeIfAbsent(entity, e -> {
                Controller[] c = new Controller[specs.size()];
                for (int i = 0; i < c.length; i++) c[i] = new Controller(specs.get(i).name);
                return c;
            });
        }
    }

    public Controller controller(T entity, String name) {
        for (Controller c : state(entity)) if (c.name.equals(name)) return c;
        return null;
    }

    /** Computes the animated pose of the entity at time (seconds, e.g. (ticksExisted+partial)/20). */
    public void animate(T entity, GeoModel model, Map<String, GeoAnimation> anims, double time, float partialTicks, Pose pose) {
        pose.reset(model);
        Controller[] cs = state(entity);
        int n = model.bones.length;
        Ctx ctx = new Ctx();
        ctx.life = time;
        for (int ci = 0; ci < cs.length; ci++) {
            Controller c = cs[ci];
            Spec<T> spec = specs.get(ci);
            if (c.last.length != n * 9) { c.last = new float[n * 9]; c.lastMask = new boolean[n]; c.from = new float[n * 9]; c.fromMask = new boolean[n]; }
            Request req = spec.fn.get(entity, c);
            GeoAnimation want = req == null ? null : anims.get(req.name);
            if (want == null) req = null;
            double tl = spec.transitionTicks / 20.0;
            if (req == null) {
                if (c.current != null) { capture(c, time, tl); c.current = null; c.anim = null; c.finished = false; }
            } else if (!req.same(c.current) || c.restart) {
                capture(c, time, tl);
                c.current = req; c.anim = want; c.start = time; c.finished = false; c.restart = false;
            }

            float[] out = new float[n * 9];
            boolean[] mask = new boolean[n];
            if (c.anim != null && !c.finished) {
                GeoAnimation a = c.anim;
                GeoAnimation.Loop mode = c.current.mode != null ? c.current.mode : a.loop;
                double t = time - c.start;
                if (a.length > 0) {
                    if (mode == GeoAnimation.Loop.LOOP) t = t % a.length;
                    else if (t > a.length) {
                        if (mode == GeoAnimation.Loop.HOLD_ON_LAST_FRAME) t = a.length;
                        else { c.finished = true; capture(c, time, tl); }
                    }
                }
                if (!c.finished) {
                    ctx.anim = t;
                    int[] idx = a.boneIndices(model);
                    for (int b = 0; b < a.bones.length; b++) {
                        int bi = idx[b];
                        if (bi < 0) continue;
                        GeoAnimation.BoneTracks bt = a.bones[b];
                        int o = bi * 9;
                        out[o + 6] = out[o + 7] = out[o + 8] = 1;
                        for (int ch = 0; ch < 3; ch++) if (bt.channels[ch] != null) bt.channels[ch].sample(t, ctx, out, o + ch * 3);
                        mask[bi] = true;
                    }
                }
            }
            // blend from the captured pose
            double tf = c.transLen <= 0 ? 1 : (time - c.transStart) / c.transLen;
            if (tf < 1) {
                float f = (float) Math.max(0, tf);
                for (int bi = 0; bi < n; bi++) {
                    if (!mask[bi] && !c.fromMask[bi]) continue;
                    int o = bi * 9;
                    for (int k = 0; k < 9; k++) {
                        float def = k >= 6 ? 1 : 0;
                        float a0 = c.fromMask[bi] ? c.from[o + k] : def;
                        float b0 = mask[bi] ? out[o + k] : def;
                        out[o + k] = a0 + (b0 - a0) * f;
                    }
                    mask[bi] = true;
                }
            }
            System.arraycopy(out, 0, c.last, 0, out.length);
            System.arraycopy(mask, 0, c.lastMask, 0, n);
            for (int bi = 0; bi < n; bi++) if (mask[bi]) pose.set(bi, out, bi * 9);
        }
        for (PoseHook<T> h : hooks) h.apply(entity, model, pose, partialTicks);
    }

    private static void capture(Controller c, double time, double tl) {
        System.arraycopy(c.last, 0, c.from, 0, c.last.length);
        System.arraycopy(c.lastMask, 0, c.fromMask, 0, c.lastMask.length);
        c.transStart = time; c.transLen = tl;
    }

    private static final class Ctx implements Molang.Context {
        double anim, life;
        @Override public double animTime() { return anim; }
        @Override public double lifeTime() { return life; }
    }

    /** Animated transform per bone, added on top of the rest pose. */
    public static final class Pose {
        /** per bone: rot xyz (radians), pos xyz (pixels), scale xyz */
        public float[] v = new float[0];
        public boolean[] hidden = new boolean[0];

        void reset(GeoModel m) {
            int n = m.bones.length;
            if (v.length != n * 9) { v = new float[n * 9]; hidden = new boolean[n]; }
            for (int i = 0; i < n; i++) {
                int o = i * 9;
                Arrays.fill(v, o, o + 6, 0f);
                v[o + 6] = v[o + 7] = v[o + 8] = 1f;
                hidden[i] = m.bones[i].hiddenByDefault;
            }
        }

        void set(int bone, float[] src, int off) { System.arraycopy(src, off, v, bone * 9, 9); }

        public void addRotation(int bone, float x, float y, float z) {
            if (bone < 0) return;
            v[bone * 9] += x; v[bone * 9 + 1] += y; v[bone * 9 + 2] += z;
        }
        public void setHidden(int bone, boolean h) { if (bone >= 0) hidden[bone] = h; }
    }
}

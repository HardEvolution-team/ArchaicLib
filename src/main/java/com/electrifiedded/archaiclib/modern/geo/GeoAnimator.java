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
 * <p>
 * Mobs with vanilla 1.19+ Java models (AnimationDefinition, not GeckoLib) work differently: all running animations are
 * <b>added up</b> and nothing is blended. Declare them with {@link #state}, {@link #layer}, {@link #walk} and
 * {@link #headLook} instead of controllers:
 * <pre>
 * new GeoAnimator&lt;EntityStalker&gt;().state("idle", e -&gt; true).walk("walk", 3, 3, e -&gt; !e.isAggressive()).headLook("headctrl")
 * </pre>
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

    /** limb swing and head angles of an entity, as RenderLivingBase hands them to a model */
    public interface Motion<T> {
        /** out: limbSwing, limbSwingAmount (0..1), head yaw relative to the body, head pitch (degrees) */
        void get(T entity, float partialTicks, float[] out);
    }

    private static final int CONTROLLER = 0, LAYER = 1, WALK = 2;

    private static final class Spec<T> {
        final String name; final int transitionTicks; final Predicate<T> fn;
        int kind = CONTROLLER;
        float maxSpeed, amount;
        Spec(String n, int t, Predicate<T> f) { name = n; transitionTicks = t; fn = f; }
    }

    private Motion<T> motion = LivingMotion::get;
    private String[] headBones = new String[0];

    private final List<Spec<T>> specs = new ArrayList<>();
    private final List<PoseHook<T>> hooks = new ArrayList<>();
    private final Map<T, Controller[]> states = new WeakHashMap<>();

    public GeoAnimator<T> controller(String name, int transitionTicks, Predicate<T> fn) {
        specs.add(new Spec<>(name, transitionTicks, fn));
        return this;
    }

    /** additive layer: the clip asked for by the predicate, added to the other layers; play-once clips hold their last frame */
    public GeoAnimator<T> layer(String name, Predicate<T> fn) {
        Spec<T> s = new Spec<>(name, 0, fn);
        s.kind = LAYER;
        specs.add(s);
        return this;
    }

    /** 1.19+ AnimationState.animateWhen: the clip runs from the moment the condition turns true, added to the others */
    public GeoAnimator<T> state(String animation, java.util.function.Predicate<T> when) {
        Request r = Request.play(animation);
        return layer(animation, (e, c) -> when.test(e) ? r : null);
    }

    /** 1.19+ HierarchicalModel.animateWalk: clip time follows the limb swing, strength the walking speed; additive */
    public GeoAnimator<T> walk(String animation, float maxSpeed, float amount, java.util.function.Predicate<T> when) {
        Request r = Request.loop(animation);
        Spec<T> s = new Spec<>(animation, 0, (e, c) -> when.test(e) ? r : null);
        s.kind = WALK; s.maxSpeed = maxSpeed; s.amount = amount;
        specs.add(s);
        return this;
    }

    /** model code "head.yRot = netHeadYaw; head.xRot = headPitch": replaces whatever the animations did on X and Y */
    public GeoAnimator<T> headLook(String... bones) { headBones = bones; return this; }

    /** other source of limb swing and head angles than the living entity itself */
    public GeoAnimator<T> motion(Motion<T> m) { motion = m; return this; }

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
        float[] mot = new float[4];
        motion.get(entity, partialTicks, mot);
        for (int ci = 0; ci < cs.length; ci++) {
            Controller c = cs[ci];
            Spec<T> spec = specs.get(ci);
            if (spec.kind != CONTROLLER) { additive(spec, c, entity, model, anims, time, ctx, mot, pose); continue; }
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
        for (String name : headBones) {
            int bi = model.boneIndex(name);
            if (bi < 0) continue;
            GeoModel.Bone b = model.bones[bi];
            pose.v[bi * 9] = (float) Math.toRadians(-mot[3]) - b.rotX;
            pose.v[bi * 9 + 1] = (float) Math.toRadians(-mot[2]) - b.rotY;
        }
        for (PoseHook<T> h : hooks) h.apply(entity, model, pose, partialTicks);
    }

    private static <T> void additive(Spec<T> spec, Controller c, T entity, GeoModel model, Map<String, GeoAnimation> anims, double time,
                                     Ctx ctx, float[] mot, Pose pose) {
        Request req = spec.fn.get(entity, c);
        GeoAnimation a = req == null ? null : anims.get(req.name);
        if (a == null) { c.current = null; c.anim = null; c.finished = false; c.restart = false; return; }
        if (!req.same(c.current) || c.restart) { c.current = req; c.anim = a; c.start = time; c.finished = false; c.restart = false; }
        double t = time - c.start;
        float k = 1;
        if (spec.kind == WALK) {
            t = mot[0] * 0.05 * spec.maxSpeed;
            k = Math.min(mot[1] * spec.amount, 1f);
            if (k <= 0) return;
        }
        GeoAnimation.Loop mode = req.mode != null ? req.mode : a.loop;
        if (mode == GeoAnimation.Loop.LOOP) { if (a.length > 0) t = t % a.length; }
        else if (t > a.length) { t = a.length; c.finished = true; }
        ctx.anim = t;
        int[] idx = a.boneIndices(model);
        float[] s = new float[3];
        for (int b = 0; b < a.bones.length; b++) {
            if (idx[b] < 0) continue;
            for (int ch = 0; ch < 3; ch++) {
                GeoAnimation.Track track = a.bones[b].channels[ch];
                if (track == null) continue;
                track.sample(t, ctx, s, 0);
                int o = idx[b] * 9 + ch * 3;
                for (int i = 0; i < 3; i++) pose.v[o + i] += (ch == 2 ? s[i] - 1 : s[i]) * k;
            }
        }
    }

    /** apart from GeoAnimator so that the animator itself loads without the game */
    private static final class LivingMotion {
        static void get(Object o, float pt, float[] out) {
            if (!(o instanceof net.minecraft.entity.EntityLivingBase)) return;
            net.minecraft.entity.EntityLivingBase e = (net.minecraft.entity.EntityLivingBase) o;
            if (!e.isRiding()) {
                out[0] = e.limbSwing - e.limbSwingAmount * (1 - pt);
                out[1] = Math.min(1f, e.prevLimbSwingAmount + (e.limbSwingAmount - e.prevLimbSwingAmount) * pt);
            }
            float body = e.prevRenderYawOffset + wrap(e.renderYawOffset - e.prevRenderYawOffset) * pt;
            float head = e.prevRotationYawHead + wrap(e.rotationYawHead - e.prevRotationYawHead) * pt;
            out[2] = wrap(head - body);
            out[3] = e.prevRotationPitch + (e.rotationPitch - e.prevRotationPitch) * pt;
        }

        private static float wrap(float a) { return net.minecraft.util.math.MathHelper.wrapDegrees(a); }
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

        /** rest pose of the model */
        public void reset(GeoModel m) {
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
        /** leaves out a bone with everything attached to it */
        public void drop(int bone) { if (bone >= 0) v[bone * 9 + 6] = v[bone * 9 + 7] = v[bone * 9 + 8] = 0; }
        public void setHidden(int bone, boolean h) { if (bone >= 0) hidden[bone] = h; }
    }
}

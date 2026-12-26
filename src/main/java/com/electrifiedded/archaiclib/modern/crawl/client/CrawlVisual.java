package com.electrifiedded.archaiclib.modern.crawl.client;

import com.electrifiedded.archaiclib.modern.crawl.EntityCrawler;
import com.electrifiedded.archaiclib.modern.mesh.IksmMesh;
import com.electrifiedded.archaiclib.modern.mesh.IksmPose;
import com.electrifiedded.archaiclib.modern.world.VoxelQuery;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.List;

/**
 * Poses a crawler without a single keyframe. Every frame: the room around the body picks a {@link CrawlRig.Stance}
 * (upright, stooped, on all fours, flat), each limb keeps hold of the real block surface it stands on and steps to
 * a new one when the body has moved on, the hips ride on the heights of the planted limbs (so a block is walked up,
 * not jumped), fingers lie on the surface or fold over its edge, the neck follows what it looks at and loose parts
 * hang down. The hips are towed behind the chest and follow its trail, so a long body bends round corners and over
 * steps instead of turning as one stick. Subclasses pick stances and add character in {@link #act}.
 */
@SideOnly(Side.CLIENT)
public abstract class CrawlVisual<T extends EntityCrawler> {
    /** a place on a block surface */
    protected static final class Hold {
        final Vector3d pos = new Vector3d(), normal = new Vector3d(0, 1, 0);
        Hold() {}
        Hold(Vector3d p, Vector3d n) { pos.set(p); normal.set(n); }
        void set(Hold h) { pos.set(h.pos); normal.set(h.normal); }
    }

    protected static final class LimbState {
        /** null: nothing to hold on to, the limb hangs */
        Hold hold;
        final Hold from = new Hold();
        final Vector3d dirFrom = new Vector3d(0, 0, 1), dir = new Vector3d(0, 0, 1);
        double swing = 1, swingTime = 0.2, lift, sinceStep, sinceStart = 9, lastTry, err;
        /** where it would like to stand now, and how fast that place moves */
        final Vector3d home = new Vector3d(), homeVel = new Vector3d();
        boolean homed;
        /** pitch of the hand or foot, + = heel up, toes still down */
        double pitch;
        /** how far the roll of the foot carries the ankle from its place over a flat foot */
        final Vector3f heel = new Vector3f();
        /** hand relative to the body in the last frame; what is left of a sudden change of plan, fades */
        final Vector3f last = new Vector3f(), rest = new Vector3f();
        boolean lasted;
        /** the way elbow or knee points now, zero before the first frame */
        final Vector3f pole = new Vector3f();
        final Quaternionf orientation = new Quaternionf();
        boolean oriented;
        double reachedAt = -10;
        /** 1 = on the surface, 0 = hangs free */
        float grip;
        final Vector3f at = new Vector3f(), up = new Vector3f(0, 1, 0), forward = new Vector3f(0, 0, 1);
        final Vector3f hang = new Vector3f(), hangVel = new Vector3f();
        boolean hangReady;
        final float[] curl = new float[8], curlTo = new float[8];
        /** set by {@link #act}: reach for a world point */
        public Vector3d reach;
        public Vector3f palm;
        public float reachWeight, reachNow;
        final Vector3d reachPos = new Vector3d();

        boolean swinging() { return swing < 1; }
    }

    /** one end of the body: the chest with the hands, or the hips with the feet */
    protected static final class End {
        /** 0.45 over the surface; axes there */
        public final Vector3d at = new Vector3d(), up = new Vector3d(0, 1, 0), fwd = new Vector3d(0, 0, 1), left = new Vector3d(1, 0, 0), vel = new Vector3d();
        /** the ground its limbs stand on, smoothed */
        final Vector3d ground = new Vector3d(), groundVel = new Vector3d();

        void axes(Vector3d u, Vector3d f) {
            up.set(u).normalize();
            fwd.set(f).fma(-f.dot(up), up);
            if (fwd.lengthSquared() < 1e-6) fwd.set(up.y, up.z, up.x).fma(-up.dot(up.y, up.z, up.x), up);
            fwd.normalize();
            up.cross(fwd, left);
        }

        /** velocity along the surface */
        Vector3d flat() { return new Vector3d(vel).fma(-vel.dot(up), up); }

        /** critically damped, but keeps pace with the motion along the surface: only bumps are smoothed */
        void settle(Vector3d to, double tau, double dt, boolean snap) {
            if (snap || ground.distanceSquared(to) > 9) { ground.set(to); groundVel.zero(); return; }
            ground.fma(dt, flat());
            double o = 2 / tau, x = o * dt, k = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x);
            Vector3d off = new Vector3d(ground).sub(to), t = new Vector3d(off).mul(o).add(groundVel).mul(dt);
            groundVel.fma(-o, t).mul(k);
            ground.set(to).fma(k, off.add(t));
        }
    }

    private static final class Spring { final Vector3f dir = new Vector3f(), vel = new Vector3f(); boolean ready; }

    protected final T e;
    protected final CrawlRig rig;
    protected final IksmMesh mesh;
    public final IksmPose pose;
    protected final VoxelQuery q;
    protected final LimbState[] limbs;
    private final Spring[] springs;

    /** seconds, only grows while it is on the screen */
    protected double time;
    /** middle of the body, its axes (left, up, ahead), velocity in blocks per second */
    protected final Vector3d origin = new Vector3d(), up = new Vector3d(0, 1, 0), fwd = new Vector3d(0, 0, 1), left = new Vector3d(1, 0, 0), vel = new Vector3d();
    protected double speed;
    private final Vector3d lastOrigin = new Vector3d(), accel = new Vector3d();
    private double lastNow = -1;
    /** free height over the surface now and a little ahead, free width to the sides */
    protected double clear = 3, narrow = 1;
    private double clearRaw = 3, narrowRaw = 1, roomTimer;
    protected CrawlRig.Stance stance;
    private CrawlRig.Stance toStance;
    /** chest and hips */
    protected final End front = new End(), hind = new End();
    /** which way the back faced along the way it came: {distance, x, y, z} */
    private final java.util.ArrayDeque<double[]> trail = new java.util.ArrayDeque<>();
    private double travelled;
    private final Integer[] order;
    private double roll, sway, dip, shoulders, hips;
    private float nod, nodTo;
    private final Vector3f shiftVel = new Vector3f();
    private final Vector3d lean = new Vector3d();
    private float gazeWeight;
    private final Vector3f gazeDir = new Vector3f(0, 0, 1);
    /** 0..1 how strongly the head is held on target, set by {@link #act} */
    protected float gaze = 1;
    /** highest lift of a stepping foot, in model units */
    protected double maxLift = 0.45;
    /** the rhythm of the steps, 0..1; how much it trots instead of walking; length of a whole cycle in blocks and seconds, share of it on the ground */
    protected double phase, trot, stride = 1, cycle = 1, duty = 0.7;
    /** how fast the places to stand on move, blocks per second: also when it only turns */
    protected double going;
    private final Vector3f shift = new Vector3f();
    private final Matrix4f root = new Matrix4f();
    private final Quaternionf rootRot = new Quaternionf();

    protected CrawlVisual(T e, CrawlRig rig) {
        this.e = e; this.rig = rig; this.mesh = rig.mesh;
        pose = new IksmPose(mesh);
        q = new VoxelQuery(e.world);
        limbs = new LimbState[rig.limbs.size()];
        for (int i = 0; i < limbs.length; i++) limbs[i] = new LimbState();
        order = new Integer[limbs.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        springs = new Spring[rig.dangles.size()];
        for (int i = 0; i < springs.length; i++) springs[i] = new Spring();
    }

    // ------------------------------------------------------------------ for subclasses

    /** the stance for the room it has; {@code wall} 0 on a floor, 1 on a wall or ceiling */
    protected abstract CrawlRig.Stance stance(double clear, float wall);

    /** extra rotations on {@link #pose} (already holding the stance), reaches, jaws, breath */
    protected abstract void act(double dt);

    /** a hand or foot has come down */
    protected void step(int limb, Vector3d at, double speed) {}

    /** how fast the stance changes, 1/s */
    protected double stanceRate() { return 5; }

    protected static float approach(float v, float to, double rate, double dt) { return v + (to - v) * (float) (1 - Math.exp(-rate * dt)); }

    /** asks a hand to reach for a world point with a weight of 0..1 (call every frame) */
    protected void reach(int limb, Vector3d point, Vector3f palm, float weight) {
        LimbState s = limbs[limb];
        s.reach = point; s.palm = palm; s.reachWeight = weight; s.reachedAt = time;
    }

    public Vector3d world(int node) {
        Vector3f p = pose.at(node, new Vector3f());
        return new Vector3d(origin).add(p.x, p.y, p.z);
    }

    // ------------------------------------------------------------------ frame

    /** @return false when nothing moved since the last call (second render pass, paused game) */
    public final boolean update(double x, double y, double z, float pt) {
        double now = (e.ticksExisted + pt) / 20.0, dt = lastNow < 0 ? 0 : now - lastNow;
        if (lastNow >= 0 && Math.abs(dt) < 1e-5) return false;
        lastNow = now;
        origin.set(x, y, z);
        e.upPrev.lerp(e.upNow, pt, up).normalize();
        e.fwdPrev.lerp(e.fwdNow, pt, fwd);
        fwd.fma(-fwd.dot(up), up).normalize();
        up.cross(fwd, left);
        boolean cut = stance == null || dt < 0 || dt > 0.6 || lastOrigin.distance(origin) > 3;
        dt = Math.max(1e-3, Math.min(0.1, dt));
        time += dt;
        Vector3d v = cut ? new Vector3d() : new Vector3d(origin).sub(lastOrigin).div(dt);
        Vector3d old = new Vector3d(vel);
        vel.lerp(v, 1 - Math.exp(-14 * dt));
        accel.lerp(new Vector3d(vel).sub(old).div(dt), 1 - Math.exp(-12 * dt));
        lastOrigin.set(origin);
        speed = vel.length();

        room(dt, cut);
        float wall = (float) Math.max(0, Math.min(1, (0.8 - up.y) / 0.35));
        CrawlRig.Stance want = stance(clear, wall);
        // two steps of smoothing: the body gathers way and comes to rest instead of starting at full speed
        float blend = (float) (1 - Math.exp(-1.7 * stanceRate() * dt));
        toStance = cut ? want : CrawlRig.Stance.mix(toStance, want, blend);
        stance = cut ? want : CrawlRig.Stance.mix(stance, toStance, blend);

        tow(dt, cut);
        rhythm(dt, cut);
        for (LimbState l : limbs) l.reachWeight = 0;
        torso(dt, cut);
        if (cut) { plantAll(); torso(dt, true); }
        gait(dt);
        limbsIk(dt);
        dangle(dt, cut);
        pose.solve(root);
        return true;
    }

    /** looks for low ceilings and close walls, also where it is going */
    private void room(double dt, boolean now) {
        roomTimer -= dt;
        if (roomTimer <= 0 || now) {
            roomTimer = 0.06;
            double top = stanceTop(), c = top;
            for (int i = -1; i <= 3; i++) {
                Vector3d p = new Vector3d(origin);
                double ahead = i * (0.55 * rig.scale + (i > 0 ? speed * 0.05 : 0));
                if (i < 0 && !now) p.set(hind.at);
                else if (i != 0) {
                    Vector3d d = new Vector3d(fwd).mul(Math.signum(i));
                    VoxelQuery.Hit h = q.raycast(origin, d, Math.abs(ahead));
                    if (h != null) continue;
                    p.fma(ahead, fwd);
                }
                VoxelQuery.Hit h = q.raycast(p, i < 0 && !now ? hind.up : up, top - 0.45);
                if (h != null) c = Math.min(c, h.dist + 0.45);
            }
            clearRaw = c;
            double w = 2;
            for (int s = -1; s <= 1; s += 2) {
                VoxelQuery.Hit h = q.raycast(origin, new Vector3d(left).mul(s), 1.2 * rig.scale);
                w = Math.min(w, h == null ? 1.2 * rig.scale : h.dist);
            }
            narrowRaw = w;
        }
        double k = now ? 1 : 1 - Math.exp(-(clearRaw < clear ? 11 : 4) * dt);
        clear += (clearRaw - clear) * k;
        narrow += (narrowRaw - narrow) * (now ? 1 : 1 - Math.exp(-6 * dt));
    }

    /** as high as it can ever stand up, blocks */
    protected abstract double stanceTop();

    /** the hips follow the chest like a trailer: along the way it came, never through blocks */
    private void tow(double dt, boolean cut) {
        front.at.set(origin); front.vel.set(vel); front.axes(up, fwd);
        double len = Math.max(0.05, -stance.pelvisZ * rig.scale), hands = Math.max(0, Math.min(1, stance.hands));
        boolean air = e.airborne();
        if (cut) { trail.clear(); travelled = 0; } else travelled += new Vector3d(vel).mul(dt).length();
        if (trail.isEmpty() || travelled - trail.getLast()[0] > 0.06 || new Vector3d(trail.getLast()[1], trail.getLast()[2], trail.getLast()[3]).dot(up) < 0.995)
            trail.addLast(new double[]{travelled, up.x, up.y, up.z});
        while (trail.size() > 1 && trail.getFirst()[0] < travelled - len) trail.removeFirst();

        Vector3d was = new Vector3d(hind.at), back = new Vector3d(fwd).negate();
        if (cut) { hind.at.set(origin).fma(len, back); hind.up.set(up); }
        Vector3d d = new Vector3d(hind.at).sub(origin);
        double dl = d.length();
        if (dl < 1e-3) d.set(back); else d.div(dl);
        // standing upright the hips are right under the chest and turn with it, on all fours they are dragged round
        Vector3d want = new Vector3d(back).fma(-back.dot(hind.up), hind.up), flat = new Vector3d(d).fma(-d.dot(hind.up), hind.up);
        double fl = flat.length(), rate = air ? 8 : 14 + (2.2 - 14) * hands;
        if (air || hands < 0.3) d.lerp(back, 1 - Math.exp(-rate * dt));
        else if (want.length() > 0.3 && fl > 1e-3) {
            d.sub(flat);
            if (flat.dot(want) < -0.9 * fl * want.length()) flat.fma(0.2 * fl, left);
            d.add(flat.lerp(want.normalize(fl), 1 - Math.exp(-rate * dt)).normalize(fl));
        }
        if (d.lengthSquared() < 1e-6) d.set(back);
        hind.at.set(origin).fma(len, d.normalize());

        Vector3d u = new Vector3d(up);
        if (!air && hands > 0.3) {
            double[] f = trail.getFirst();
            u.set(f[1], f[2], f[3]);
            if (u.dot(up) < 0.99 && q.raycast(hind.at, new Vector3d(u).negate(), 1.4) == null && q.raycast(hind.at, new Vector3d(up).negate(), 1.4) != null) u.set(up);
        }
        Vector3d nu = new Vector3d(hind.up);
        if (nu.dot(u) < -0.95) nu.fma(0.3, d);
        nu.lerp(u, cut ? 1 : 1 - Math.exp(-11 * dt));
        if (nu.lengthSquared() < 1e-6) nu.set(u);
        nu.normalize();
        if (q.inside(hind.at)) {
            VoxelQuery.Hit h = q.raycast(origin, d, len);
            if (h != null) hind.at.set(h.point).fma(0.42, h.normal); else hind.at.set(origin);
        }
        VoxelQuery.Surface s = q.surface(hind.at, 0.45);
        if (s.found && s.dist > 1e-4 && s.dist < 0.42) hind.at.fma((0.42 - s.dist) / s.dist, new Vector3d(hind.at).sub(s.closest));
        if (!air && hands > 0.3) {
            VoxelQuery.Hit h = q.raycast(hind.at, new Vector3d(nu).negate(), 1.6);
            if (h != null && h.normal.dot(nu) > 0.6) hind.at.fma((0.45 - h.dist) * (cut ? 1 : 1 - Math.exp(-12 * dt)), nu);
        }
        Vector3d axis = new Vector3d(origin).sub(hind.at);
        if (axis.lengthSquared() < 1e-6) axis.set(fwd);
        axis.normalize().lerp(fwd, 1 - hands);
        hind.axes(nu, axis);
        if (cut) hind.vel.zero(); else {
            Vector3d v = new Vector3d(hind.at).sub(was).div(dt);
            double most = 2 * speed + 1.5, now = v.length();
            if (now > most) v.mul(most / now); // squeezed out of a block: glides there
            hind.vel.lerp(v, 1 - Math.exp(-14 * dt));
        }
    }

    protected final End end(CrawlRig.Limb l) { return l.hand ? front : hind; }

    /** hips, spine, neck */
    private void torso(double dt, boolean snap) {
        float sc = rig.scale;
        double hands = Math.max(0, Math.min(1, stance.hands));
        // what the planted limbs say about the ground, over the surface under each end
        double low = 1e9, sum = 0, lf = 0, rt = 0, swingL = 0, swingR = 0;
        int n = 0, ln = 0, rn = 0, fn = 0, hn = 0;
        Vector3d fp = new Vector3d(), hp = new Vector3d(), g0 = new Vector3d(origin).fma(-0.45, up);
        double[] ahead = new double[4];
        for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            End o = end(l);
            if (s.swinging() && !(l.hand && hands < 0.5)) { double b = Math.sin(Math.PI * s.swing); if (l.side > 0) swingL += b; else swingR += b; }
            if (l.index < 4) ahead[l.index] = f(o.fwd).dot(s.at) - (float) new Vector3d(o.at).sub(origin).dot(o.fwd);
            if (s.hold == null || s.grip < 0.4 || l.hand && hands < 0.5 || s.hold.normal.dot(o.up) < 0.5) continue;
            Vector3d p = new Vector3d(s.from.pos).lerp(s.hold.pos, s.swinging() ? smooth(s.swing) : 1);
            double h = new Vector3d(p).sub(o.at).dot(o.up) + 0.45, hc = Math.max(-1.1 * sc, Math.min(1.1 * sc, h));
            p.fma(hc - h, o.up);
            if (l.hand) { fp.add(p); fn++; } else { hp.add(p); hn++; low = Math.min(low, hc); sum += hc; n++; }
            if (l.side > 0) { lf += hc; ln++; } else { rt += hc; rn++; }
        }
        double feet = hn > 0 ? sum / hn : 0, upright = hn > 0 ? feet * 0.4 + low * 0.6 : 0, chest = 0;
        if (fn > 0) {
            fp.div(fn);
            double hf = new Vector3d(fp).sub(g0).dot(up);
            chest = hf;
            if (hn > 0) { // the chest hangs between hands and feet
                hp.div(hn);
                double hh = new Vector3d(hp).sub(g0).dot(up), span = new Vector3d(fp).sub(hp).dot(fwd);
                double k = span < 0.2 ? 0.6 : Math.max(0.4, Math.min(0.9, new Vector3d(g0).sub(hp).dot(fwd) / span));
                k = 1 - (1 - k) * Math.max(0, up.dot(hind.up));
                chest = hh + (hf - hh) * k;
            }
        }
        // and what lies where the limbs are about to stand
        double pf = probe(front, 0), ph = probe(hind, 1);
        chest = fn == 0 ? pf * 0.6 : pf > chest ? chest * 0.5 + pf * 0.5 : chest * 0.6 + pf * 0.3; // rises before the step
        feet = hn == 0 ? ph * 0.6 : ph < feet ? feet * 0.85 + ph * 0.15 : feet * 0.7 + ph * 0.3; // going down the hips stay up until the feet have left
        // the belly and the head pass over what sticks out under them; a rise too steep to step on is a wall and does not count
        double body = Math.max(0.05, -stance.pelvisZ * sc), belly = Math.max(0.07, stance.pelvisY - 0.40 - 0.12 * Math.min(1, speed / 4)) * sc;
        double spare = 0.35 * sc;
        if (hands > 0.5) {
            double last = 0, up1 = 0, up2 = 0;
            for (double z = 0; z < 1.35 * sc + 0.12 * speed; z += 0.45) {
                double g = terrain(front, new Vector3d(origin).fma(z, fwd));
                if (Double.isNaN(g) || g > last + 1.15) break;
                last = g;
                up1 = Math.max(up1, g - belly - chest); spare = Math.min(spare, chest + belly - g);
            }
            for (double z = 0; z < body; z += 0.45) {
                double g = terrain(hind, new Vector3d(hind.at).fma(z, hind.fwd));
                if (!Double.isNaN(g)) { double k = g - belly - (feet + (chest + up1 - feet) * z / body); up2 = Math.max(up2, k); spare = Math.min(spare, -k); }
            }
            chest += up1 + up2; feet += up2;
        }
        // forearms longer than upper arms cannot fold: the shoulders have to be high enough over the hands for them to pass
        for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            double near = l.ik.near(rig.scale);
            End o = end(l);
            if (near < 0.3 || s.hold == null || l.hand && hands < 0.5 || s.hold.normal.dot(o.up) < 0.5) continue;
            Vector3d on = s.swinging() ? new Vector3d(s.from.pos).lerp(s.hold.pos, smooth(s.swing)) : new Vector3d(s.hold.pos); // rises with the hand, not before it
            double need = on.sub(o.at).dot(o.up) + 0.45 + near * 0.9 + l.sole * sc - (stance.pelvisY + mesh.bind[l.ik.upper].y - mesh.bind[rig.pelvis].y) * sc;
            if (l.hand) chest = Math.max(chest, need); else feet = Math.max(feet, need);
        }
        double room = Math.max(0, clear - stance.height * sc);
        chest = Math.min(room, upright + (chest - upright) * hands);
        feet = Math.min(room, upright + (feet - upright) * hands);
        double tau = 0.13 * Math.sqrt(sc), rise = 0.6 / (1 + 0.15 * speed); // at a run it has to get up sooner
        front.settle(new Vector3d(g0).fma(chest, up), new Vector3d(front.ground).sub(g0).dot(up) < chest ? tau * rise : tau, dt, snap);
        hind.settle(new Vector3d(hind.at).fma(feet - 0.45, hind.up), new Vector3d(hind.ground).sub(hind.at).dot(hind.up) + 0.45 < feet ? tau * rise : tau, dt, snap);

        double o = hands > 0.5 && ln > 0 && rn > 0 ? Math.atan2(lf / ln - rt / rn, 1.4 * sc) * 0.6 : 0;
        roll += (o - roll) * (snap ? 1 : 1 - Math.exp(-7 * dt));
        // the weight goes over to the side that stands; upright it rises over the standing leg, on all fours it sinks towards the lifted one
        sway += ((swingR - swingL) * (0.10 - 0.05 * hands) - sway) * (1 - Math.exp(-9 * dt));
        dip += ((swingL + swingR) * (0.03 * hands - 0.045 * (1 - hands)) - dip) * (1 - Math.exp(-10 * dt));

        Vector3d axis = new Vector3d(front.ground).sub(hind.ground);
        if (axis.lengthSquared() < 1e-6) axis.set(fwd);
        axis.normalize().lerp(fwd, 1 - hands);
        // A step can put the chest directly above the hips. Keep a forward component.
        axis.fma(Math.max(0, 0.32 - axis.dot(fwd)), fwd).normalize();
        Vector3d ud = new Vector3d(up).add(hind.up);
        if (ud.lengthSquared() < 0.05) ud.set(up);
        Vector3d push = new Vector3d(accel).fma(-accel.dot(up), up).mul(0.012);
        if (push.length() > 0.14) push.normalize(0.14);
        lean.lerp(snap ? new Vector3d() : push, snap ? 1 : 1 - Math.exp(-5 * dt));
        Vector3f a = f(axis), u = f(ud.normalize().add(lean));
        Quaternionf want = CrawlRig.basis(u, a, new Quaternionf());
        if (snap) rootRot.set(want); else rootRot.slerp(want, (float) (1 - Math.exp(-16 * dt)));
        Vector3f ru = rootRot.transform(new Vector3f(0, 1, 0)), ra = rootRot.transform(new Vector3f(0, 0, 1)), rl = rootRot.transform(new Vector3f(1, 0, 0));
        root.translationRotateScale(rel(hind.ground).add(new Vector3f(ra).mul(-stance.pelvisZ * sc)).add(new Vector3f(ru).mul((float) -dip * sc)).add(new Vector3f(rl).mul((float) sway * sc)), rootRot, sc);

        pose.reset();
        Vector3f rest = mesh.bind[rig.pelvis];
        pose.offset[rig.pelvis].set(0, stance.pelvisY - rest.y, stance.pelvisZ - rest.z);
        pose.turn(rig.pelvis, stance.pitch, 0, (float) roll);
        for (int i = 0; i < rig.spine.length; i++) pose.turn(rig.spine[i], stance.spine[i], 0, 0);
        act(dt);
        pose.solve(root);

        // hips turn with the feet, shoulders with the hands (upright: against the feet)
        double step = Math.max(-0.35, Math.min(0.35, (ahead[2] - ahead[3]) / sc * 0.22));
        double arms = Math.max(-0.35, Math.min(0.35, (ahead[0] - ahead[1]) / sc * 0.22));
        hips = approach((float) hips, (float) -step, 9, dt);
        shoulders = approach((float) shoulders, (float) (-arms * hands + step * 1.3 * (1 - hands)), 9, dt);
        twist(rig.pelvis, ru, hips);
        // the spine bends from where the hips head to where the chest heads
        Vector3f to = f(fwd), bend = new Vector3f(ra).cross(to);
        double angle = Math.atan2(bend.length(), ra.dot(to)) * 0.75;
        if (bend.lengthSquared() < 1e-6f) bend.set(ru); else bend.normalize();
        angle = Math.min(angle, 1.15);
        for (int i = 0; i < 3 && i < rig.spine.length; i++) {
            twist(rig.spine[i], bend, angle / 3);
            twist(rig.spine[i], ru, (shoulders - hips) / 3);
        }

        // hips come down (or up) so that planted limbs stay within reach
        Vector3f shift = new Vector3f(), sh = new Vector3f();
        for (int pass = 0; pass < 2; pass++) for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            if (s.hold == null || s.swinging() || s.grip < 0.9f || l.hand && stance.hands < 0.5f) continue;
            pose.at(l.ik.upper, sh).add(shift);
            Vector3f d = rel(s.hold.pos).add(f(s.hold.normal).mul(l.sole * sc)).add(s.heel).sub(sh);
            float over = d.length() - l.ik.reach(sc) * 0.985f;
            if (over > 0) shift.add(d.normalize().mul(Math.min(over, 0.35f * sc)));
            else { // folded as far as it goes: it pushes the body away
                float under = l.ik.near(sc) - d.length();
                if (under > 0 && d.lengthSquared() > 1e-4f) shift.sub(d.normalize().mul(Math.min(under, 0.3f * sc)));
            }
        }
        // but a limb left behind does not drag the belly into the ground: it has to let go and step
        float sink = -shift.dot(ru) - (float) Math.max(0, spare);
        if (sink > 0) shift.add(new Vector3f(ru).mul(sink));
        // and never into a ceiling or a wall next to it
        Vector3f uf = f(up), lf3 = f(left);
        float high = shift.dot(uf) - (float) room, wide = shift.dot(lf3), side = (float) Math.max(0, narrow - 0.38);
        if (high > 0) shift.fma(-high, uf);
        if (Math.abs(wide) > side) shift.fma(Math.signum(wide) * side - wide, lf3);
        if (snap) { this.shift.set(shift); shiftVel.zero(); }
        else { // critically damped spring, stable for any frame time
            float w = shift.lengthSquared() < this.shift.lengthSquared() ? 8 : 13, x = w * (float) dt, k = 1 / (1 + x + 0.48f * x * x + 0.235f * x * x * x);
            Vector3f off = new Vector3f(this.shift).sub(shift), t = new Vector3f(off).mul(w).add(shiftVel).mul((float) dt);
            shiftVel.sub(new Vector3f(t).mul(w)).mul(k);
            this.shift.set(shift).add(off.add(t).mul(k));
        }
        shift.set(this.shift);
        if (shift.lengthSquared() > 1e-8f) {
            root.setTranslation(root.getTranslation(new Vector3f()).add(shift));
            pose.solve(root);
        }
        look(dt);
        lift(dt, snap);
    }

    /** the neck bends up where the head would go into a step or the ground */
    private void lift(double dt, boolean snap) {
        int n = rig.neck.length;
        Vector3f base = pose.at(rig.neck[0], new Vector3f()), at = pose.at(rig.neck[n - 1], new Vector3f()), u = f(up);
        Vector3f d = new Vector3f(at).sub(base), out = new Vector3f(d).fma(-d.dot(u), u);
        float want = 0, len = d.length();
        if (len > 1e-3f && out.length() > 0.2f * len) {
            out.normalize();
            double top = -9, ceil = 9;
            for (int i = -1; i < 3; i++) { // from the throat to the face
                Vector3d p = new Vector3d(origin).add(at.x, at.y, at.z).fma(i * (0.16 * rig.scale + 0.03 * speed), new Vector3d(out));
                double g = terrain(front, p);
                Vector3d low = new Vector3d(p).fma(-new Vector3d(p).sub(front.at).dot(up), up);
                if (q.segmentClear(front.at, low)) {
                    VoxelQuery.Hit c = q.raycast(low, up, 2 * rig.scale);
                    if (c != null) ceil = Math.min(ceil, c.dist + 0.45);
                } else if (ceil < 9) g = Double.NaN;
                if (!Double.isNaN(g) && g < ceil) top = Math.max(top, g);
            }
            double h = at.dot(u) - rel(front.at).dot(u) + 0.45, r = 0.22 * rig.scale, need = Math.min(top, h + 1.2) + r - h, over = h + r - ceil;
            if (over > 0 || need > -over && ceil < 9) need = top > -9 && ceil - top < 2 * r ? (ceil + top) / 2 - h : over > 0 ? -over : Math.min(need, -over);
            if (over > 0 || top > -9 && need > 0) {
                double a = Math.asin(Math.max(-1, Math.min(1, d.dot(u) / len)));
                want = (float) Math.max(-0.9, Math.min(1.2, Math.asin(Math.max(-0.95, Math.min(0.95, d.dot(u) / len + need / len))) - a));
            }
        }
        nodTo = snap ? want : approach(nodTo, want, want > nodTo ? 16 + 2 * speed : 9, dt); // twice smoothed, the head never snaps
        nod = snap ? want : approach(nod, nodTo, 16 + 2 * speed, dt);
        if (Math.abs(nod) < 0.01f || out.lengthSquared() < 1e-6f) return;
        Vector3f axis = new Vector3f(out).cross(u).normalize();
        // the joints at the root of the neck do the work, the skull itself keeps its aim
        int k = Math.max(1, n - 1);
        for (int i = 0; i < k; i++) twist(rig.neck[i], axis, nod / k);
        if (n > 1) twist(rig.neck[n - 1], axis, -nod * 0.6);
    }

    /** mean height of the ground where a pair of limbs wants to stand, over the surface under that end of the body */
    private double probe(End e, int pair) {
        double sum = 0; int n = 0;
        for (CrawlRig.Limb l : rig.limbs) {
            if (l.index / 2 != pair) continue;
            double h = terrain(e, home(l, new Vector3d()).fma(0.45, e.up));
            if (!Double.isNaN(h)) { sum += h; n++; }
        }
        return n == 0 ? 0 : sum / n;
    }

    /** height of the ground at a point next to one end of the body, felt from above; NaN: a wall or nothing there */
    private double terrain(End e, Vector3d p) {
        double top = 2 * rig.scale;
        VoxelQuery.Hit c = q.raycast(e.at, e.up, top);
        if (c != null) top = c.dist - 0.05;
        VoxelQuery.Hit h = q.raycast(new Vector3d(p).fma(top, e.up), new Vector3d(e.up).negate(), top + 0.45 + 0.9 * rig.scale);
        return h == null || h.normal.dot(e.up) < 0.5 ? Double.NaN : h.point.dot(e.up) - e.at.dot(e.up) + 0.45;
    }

    private void twist(int node, Vector3f axis, double angle) {
        if (Math.abs(angle) < 1e-4) return;
        pose.twist(node, new Quaternionf().fromAxisAngleRad(axis, (float) angle));
        pose.solve(root);
    }

    private void look(double dt) {
        Vector3d p = e.isEntityAlive() ? e.lookPoint(net.minecraft.client.Minecraft.getMinecraft().getRenderPartialTicks()) : null;
        int head = rig.neck[rig.neck.length - 1];
        Vector3f at = pose.at(head, new Vector3f());
        float want = 0;
        if (p != null) {
            Vector3f d = rel(p).sub(at);
            if (d.lengthSquared() > 0.05f) {
                d.normalize();
                // not over its own shoulder
                want = gaze * (float) smooth((d.dot(f(fwd)) + 0.65) / 0.45);
                if (gazeWeight < 0.02f) gazeDir.set(d);
                else {
                    float a = gazeDir.angle(d);
                    if (a > 1e-3f) new Quaternionf().slerp(new Quaternionf().rotationTo(gazeDir, d), Math.min((float) (1 - Math.exp(-7 * dt)), (float) (5 * dt) / a)).transform(gazeDir).normalize();
                }
            }
        }
        gazeWeight = approach(gazeWeight, want, 4, dt);
        if (gazeWeight < 0.01f) return;
        for (int i = 0; i < rig.neck.length; i++) {
            Vector3f f = pose.world[head].transformDirection(new Vector3f(0, 0, 1)).normalize();
            float dot = Math.max(-1, Math.min(1, f.dot(gazeDir))), a = (float) Math.acos(dot);
            if (a < 0.01f) break;
            Vector3f axis = new Vector3f(f).cross(gazeDir);
            if (axis.lengthSquared() < 1e-6f) axis.set(f(up));
            float t = Math.min(a * rig.neckShare[i], 0.85f) * gazeWeight;
            pose.twist(rig.neck[i], new Quaternionf().fromAxisAngleRad(axis.normalize(), t));
            pose.solve(root);
        }
    }

    // ------------------------------------------------------------------ steps

    private Vector3d home(CrawlRig.Limb l, Vector3d out) {
        float[] h = stance.home[l.index / 2];
        End o = end(l);
        double sc = rig.scale, x = Math.min(h[0] * sc, Math.max(0.16, narrow - 0.1));
        return out.set(o.at).fma(-0.45, o.up).fma(l.side * x, o.left).fma((l.hand ? h[1] : h[1] - stance.pelvisZ) * sc, o.fwd);
    }

    private Vector3d joint(CrawlRig.Limb l) {
        Vector3f p = pose.at(l.ik.upper, new Vector3f());
        Vector3d s = new Vector3d(origin).add(p.x, p.y, p.z), c = end(l).at;
        return q.inside(s) || !q.segmentClear(c, s) ? new Vector3d(c) : s;
    }

    private void plantAll() {
        for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            Vector3d h = home(l, new Vector3d());
            s.hold = l.hand && stance.hands < .5f ? touch(l, joint(l)) : find(l, h, joint(l), new Vector3d(), new Vector3d());
            s.swing = 1; s.hangReady = false; s.reachNow = 0;
            s.pole.zero(); s.oriented = false;
            s.grip = s.hold == null ? 0 : 1;
            s.dir.set(end(l).fwd);
            s.sinceStart = 9; s.pitch = 0; s.lasted = false; s.heel.zero();
            if (s.hold != null) { s.from.set(s.hold); s.dirFrom.set(s.dir); }
            feel(l, s);
            System.arraycopy(s.curlTo, 0, s.curl, 0, s.curl.length);
        }
    }

    /** the clock of the steps runs with the ground that passes by, so the feet never slide and never hurry */
    private void rhythm(double dt, boolean cut) {
        double sc = rig.scale, sum = 0;
        int n = 0;
        for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            Vector3d h = home(l, new Vector3d()), v = new Vector3d();
            if (s.homed && !cut) {
                v.set(h).sub(s.home).div(dt);
                Vector3d u = end(l).up;
                v.fma(-v.dot(u), u);
                double max = 1.5 * speed + 1.2 * sc, len = v.length();
                if (len > max) v.mul(max / len);
                s.homeVel.lerp(v, 1 - Math.exp(-9 * dt));
            } else s.homeVel.zero();
            s.home.set(h); s.homed = true;
            if (l.hand && stance.hands < 0.5f) continue;
            sum += s.homeVel.length(); n++;
        }
        going = n == 0 ? 0 : sum / n;
        double u = going / sc, hands = stance.hands >= 0.5f ? 1 : 0;
        trot = hands * smooth((u - rig.trotFrom) / 1.2);
        duty = hands > 0 ? 0.74 - 0.20 * trot : 0.62 - 0.06 * smooth(u - 1);
        double low = Math.min(1, clear / sc / 1.0); // short steps in a low tunnel
        stride = sc * Math.min(rig.stride + rig.strideGain * u, rig.maxStride / duty) * (0.6 + 0.4 * low);
        cycle = stride / Math.max(0.05 * sc, going);
        if (cut) phase = 0;
        else if (going > 0.12 * sc) phase += dt / cycle;
        phase -= Math.floor(phase);
    }

    /** 0..1 since this limb had to lift off: it swings below 1 - duty */
    private double turn(CrawlRig.Limb l) {
        double p = phase - (l.side > 0 ? 0 : 0.5) - (l.index / 2 % 2 == 0 ? 0.25 + 0.25 * trot : 0);
        return p - Math.floor(p);
    }

    private void gait(double dt) {
        boolean flying = e.airborne(), dead = !e.isEntityAlive(), walks = going > 0.12 * rig.scale;
        double sc = rig.scale;
        double swingTime = Math.max(0.13, Math.min(0.40 * Math.sqrt(sc), (1 - duty) * cycle)), stand = walks ? duty * cycle : 0;
        java.util.Arrays.sort(order, (a, b) -> Double.compare(limbs[b].err, limbs[a].err)); // who is worst off goes first
        for (int turn : order) {
            CrawlRig.Limb l = rig.limbs.get(turn);
            End o = end(l);
            LimbState s = limbs[l.index];
            s.sinceStep += dt; s.sinceStart += dt;
            if (s.swinging()) {
                s.swing = Math.min(1, s.swing + dt / s.swingTime);
                if (!s.swinging() && s.hold != null) { s.sinceStep = 0; step(l.index, s.hold.pos, speed); }
            }
            if (flying) { s.hold = null; s.swing = 1; continue; }
            if (s.swinging() || dead) continue;
            boolean free = l.hand && stance.hands < 0.5f;
            Vector3d home = s.home, joint = null;
            double reach = l.ik.reach((float) sc) * 0.97 + l.sole * sc, time = swingTime;
            boolean must = false, may = false, other = false;
            s.err = 0;
            if (s.hold == null) {
                s.lastTry += dt;
                if (s.lastTry > 0.09) { s.lastTry = 0; must = true; }
            } else {
                joint = joint(l);
                double d = world(l.ik.upper).distance(s.hold.pos);
                if (free) {
                    // arms only touch what is beside it while it passes
                    Vector3d r = new Vector3d(s.hold.pos).sub(joint);
                    if (d > reach || r.dot(fwd) < -0.25 * sc) must = true;
                } else {
                    Vector3d off = new Vector3d(s.hold.pos).sub(home);
                    double deep = Math.abs(off.dot(o.up));
                    off.fma(-off.dot(o.up), o.up);
                    double err = s.err = off.length() + Math.max(0, deep - 1.05), half = walks ? 0.5 * duty * stride : 0;
                    double behind = going < 1e-3 ? 0 : -off.dot(s.homeVel) / Math.max(1e-3, s.homeVel.length());
                    double t = turn(l), window = 1 - duty;
                    if (walks) {
                        // its turn in the rhythm, unless it has only just come down
                        may = t < window * 0.8 && s.sinceStart > 0.5 * cycle && (behind > 0.12 * half || err > 0.2 * sc);
                        if (may && t > window * 0.3) time = Math.max(0.6 * swingTime, Math.min(swingTime, (window * 1.15 - t) * cycle));
                        // left too far behind by a turn or a corner
                        if (behind > 1.35 * half + 0.08 * sc || err > 1.5 * half + 0.30 * sc) may = true;
                    } else may = s.sinceStep > 0.35 && err > 0.16 * sc && calm();
                    // the body has gone round a corner and this one still stands on the side it left
                    if (!may && s.sinceStep > 0.25 * Math.min(1.2, walks ? cycle : 1.2) && s.hold.normal.dot(o.up) < 0.45) may = other = true;
                    // an arm that leaned on a wall does not stay up there when the body has gone down
                    double high = new Vector3d(s.hold.pos).sub(o.at).dot(o.up) + 0.45;
                    must = d > reach * 1.12 || d < l.ik.near((float) sc) - l.sole * sc && s.sinceStep > 0.08 || s.sinceStep > 0.1 && high > Math.max(1.05, stance.height * sc) && s.hold.normal.dot(o.up) < 0.5;
                    if (must || err > 2 * half + 0.35 * sc) { time = Math.min(time, 0.24 * Math.sqrt(sc)); must |= !partner(l); }
                }
                if (!must && !may && s.sinceStep > 0.3 && gone(s.hold)) must = true;
            }
            if (!must && !may) continue;
            if (!free && s.hold != null && !must && partner(l)) continue;
            if (joint == null) joint = joint(l);
            // comes down where half of the way over it is still ahead
            Vector3d land = new Vector3d(s.homeVel).mul(time), pass = new Vector3d(s.homeVel).mul(stand);
            Hold h = free ? touch(l, joint) : find(l, new Vector3d(home).add(land).fma(0.5, pass), joint, land, pass);
            if (h == null) { if (free || must) s.hold = null; continue; }
            if (other && !must && h.normal.dot(o.up) < 0.45) continue;
            if (s.hold == null) s.from.set(new Hold(new Vector3d(origin).add(s.at.x, s.at.y, s.at.z).fma(-l.sole * sc, new Vector3d(s.up.x, s.up.y, s.up.z)), new Vector3d(s.up.x, s.up.y, s.up.z)));
            else s.from.set(s.hold);
            s.dirFrom.set(s.dir);
            s.hold = h;
            s.dir.set(o.fwd);
            if (!free && Math.abs(h.normal.dot(o.up)) > 0.5) s.dir.fma(l.side * rig.splay, o.left).normalize();
            if (Math.abs(h.normal.dot(o.fwd)) > 0.7) s.dir.set(o.up); // hand flat on a wall ahead: fingers up
            s.swing = 0; s.sinceStart = 0;
            double upDiff = new Vector3d(h.pos).sub(s.from.pos).dot(o.up);
            s.swingTime = free ? 0.28 * Math.sqrt(sc) : time * (1 + Math.min(0.35, Math.abs(upDiff) / sc * 0.35));
            s.lift = lift(l, s, o);
            feel(l, s);
        }
    }

    /** nobody is stepping: standing still they shift their limbs one by one */
    private boolean calm() {
        for (CrawlRig.Limb o : rig.limbs) if (limbs[o.index].swinging() && !(o.hand && stance.hands < 0.5f)) return false;
        return true;
    }

    /** the other one of the pair is in the air */
    private boolean partner(CrawlRig.Limb l) {
        LimbState o = limbs[l.index ^ 1];
        return o.swinging() && o.swing < 0.8;
    }

    /** the way of a stepping foot along the ground and the rise, 0..1 */
    private static double across(double t, double rise) {
        t = rise > 0.3 ? 0.12 + 0.88 * t - 0.12 * (1 - t) * (1 - t) : t;
        return t * t * t * (10 + t * (-15 + 6 * t));
    }
    private static double climb(double t, double rise) { return rise > 0.3 ? smooth(t / 0.6) : rise < -0.3 ? smooth((t - 0.35) / 0.65) : smooth(t); }
    private static double arch(double t) { double k = Math.pow(t, 0.85); k = 4 * k * (1 - k); return k * (0.35 + 0.65 * k); }

    private Vector3d swingAt(LimbState s, End o, double t, double lift, Vector3d out) {
        Vector3d mv = new Vector3d(s.hold.pos).sub(s.from.pos);
        double rise = mv.dot(o.up);
        mv.fma(-rise, o.up);
        return out.set(s.from.pos).fma(across(t, rise), mv).fma(rise * climb(t, rise) + lift * arch(t), o.up);
    }

    /** as high as it takes to get over whatever lies between the two places */
    private double lift(CrawlRig.Limb l, LimbState s, End o) {
        double sc = rig.scale, len = new Vector3d(s.hold.pos).distance(s.from.pos);
        double lift = Math.min(maxLift, (l.hand ? 0.13 : 0.11) + 0.03 * going / sc + 0.06 * len / sc) * sc;
        Vector3d p = new Vector3d(), down = new Vector3d(o.up).negate();
        double need = lift;
        for (double t = 0.12; t < 0.95; t += 0.08) {
            swingAt(s, o, t, 0, p);
            VoxelQuery.Hit g = q.raycast(new Vector3d(p).fma(1.3, o.up), down, 1.3);
            if (g != null && g.normal.dot(o.up) > 0.5) need = Math.max(need, (1.3 - g.dist + 0.10 * sc) / Math.max(0.3, arch(t)));
        }
        return Math.min(need, Math.max(lift, 1.3));
    }

    /** the block under a hand was broken */
    private boolean gone(Hold h) {
        Vector3d p = new Vector3d(h.pos).fma(0.05, h.normal);
        return q.raycast(p, new Vector3d(h.normal).negate(), 0.2) == null;
    }

    /**
     * The best place to stand around {@code home}: on the ground, on a step or wall in the way, or on the side of the
     * block when the ground ends. Not too far and not too close for the arm while the body passes over it, not on
     * another hand, not with an elbow in a block. Null when nothing is within reach.
     * @param land way of the shoulder until the foot comes down
     * @param pass its way while the foot stands
     */
    protected Hold find(CrawlRig.Limb l, Vector3d home, Vector3d joint, Vector3d land, Vector3d pass) {
        End o = end(l);
        double sc = rig.scale, reach = l.ik.reach(rig.scale) * 0.96 + l.sole * sc;
        Vector3d first = world(l.ik.upper).add(land), last = new Vector3d(first).add(pass);
        if (land.lengthSquared() > 1e-6) { Vector3d j = new Vector3d(joint).add(land); if (!q.inside(j) && q.segmentClear(joint, j)) joint = j; }
        Hold best = null;
        double score = 1e9;
        for (int ring = 0; ring < RINGS.length; ring++) {
            if (ring > 0 && score < 0.12 + 0.3 * RINGS[ring - 1]) break;
            int n = ring == 0 ? 1 : 8;
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI / 4, dx = Math.cos(a) * RINGS[ring] * sc, dz = Math.sin(a) * RINGS[ring] * sc;
                if (ring == 0) dx = dz = 0;
                Vector3d h = new Vector3d(home).fma(l.side * dx, o.left).fma(dz, o.fwd);
                Hold c = under(l, o, h, joint, reach * 1.35); // a little too far is better than nothing: the body follows
                if (c == null) continue;
                double r = first.distance(c.pos);
                if (r > reach * 1.35) continue;
                Vector3d d = new Vector3d(c.pos).sub(home);
                double rise = d.dot(o.up);
                d.fma(-rise, o.up);
                double k = d.length() / sc + 0.12 * Math.abs(rise) / sc + (dx < 0 ? 0.08 : 0) + (l.hand ? 0.7 : 1.5) * Math.max(0, 0.8 - c.normal.dot(o.up));
                k += strain(l, r, sc) * 5 + (r > reach * 1.04 ? 0.6 : 0) + strain(l, last.distance(c.pos), sc) * 1.5;
                double side = new Vector3d(c.pos).sub(o.at).dot(o.left) * l.side / sc;
                if (side < 0.06) k += (0.06 - side) * 4;
                for (CrawlRig.Limb m : rig.limbs) {
                    LimbState t = limbs[m.index];
                    if (m == l || t.hold == null || m.hand && stance.hands < 0.5f) continue;
                    double room = (m.hand == l.hand ? 0.24 : 0.36) * sc, gap = t.hold.pos.distance(c.pos);
                    if (gap < room) k += (room - gap) / room * 1.2;
                }
                if (k >= score) continue;
                float[] pl = stance.pole[l.index / 2];
                Vector3f pole = f(o.left).mul(l.side * pl[0]).add(f(o.up).mul(pl[1])).add(f(o.fwd).mul(pl[2])).normalize();
                k += 0.22 * blocked(l, rel(first), rel(new Vector3d(c.pos).fma(l.sole * sc + 0.02, c.normal)), pole, rig.scale);
                if (k < score) { score = k; best = c; }
            }
        }
        return best;
    }

    private static final double[] RINGS = {0, 0.16, 0.34, 0.56, 0.85};

    /** how uncomfortable this distance from shoulder to hand is: stretched out or folded up, 0 = fine */
    private double strain(CrawlRig.Limb l, double d, double sc) {
        double far = l.ik.reach(rig.scale) * 0.93 + l.sole * sc, near = l.ik.near(rig.scale) * 1.06 + l.sole * sc;
        return Math.max(0, Math.max(d - far, near - d)) / sc;
    }

    private Hold under(CrawlRig.Limb l, End o, Vector3d h, Vector3d joint, double reach) {
        double high = Math.max(0.3, new Vector3d(joint).sub(h).dot(o.up));
        Vector3d above = new Vector3d(h).fma(high, o.up), out = new Vector3d(above).sub(joint);
        double len = out.length();
        if (len > 1e-3) {
            VoxelQuery.Hit w = q.raycast(joint, out.div(len), len);
            if (w != null) {
                // Look over a riser before treating its vertical face as a handhold.
                Vector3d top = new Vector3d(h).fma(1.15, o.up);
                Vector3d start = new Vector3d(joint).fma(1.15 - high, o.up);
                if (high < 1.15 && q.segmentClear(joint, start) && q.segmentClear(start, top) && !q.inside(top)) {
                    VoxelQuery.Hit tread = q.raycast(top, new Vector3d(o.up).negate(), 1.15);
                    if (tread != null && tread.normal.dot(o.up) > .6 && joint.distance(tread.point) < reach)
                        return room(l, o, edge(new Hold(tread.point, tread.normal)));
                }
                return joint.distance(w.point) < reach ? edge(new Hold(w.point, w.normal)) : null;
            }
        }
        Vector3d down = new Vector3d(o.up).negate();
        VoxelQuery.Hit g = q.raycast(above, down, high + 1.3 * rig.scale);
        if (g != null && joint.distance(g.point) < reach) return room(l, o, edge(new Hold(g.point, g.normal)));
        // over the edge: feel back under the lip
        Vector3d below = new Vector3d(h).fma(-0.35, o.up), in = new Vector3d(o.at).fma(-0.8, o.up).sub(below);
        double il = in.length();
        if (il < 1e-3 || q.inside(below)) return null;
        VoxelQuery.Hit s = q.raycast(below, in.div(il), il);
        return s != null && joint.distance(s.point) < reach ? new Hold(s.point, s.normal) : null;
    }

    /** toes need room: not with the nose against a riser */
    private Hold room(CrawlRig.Limb l, End o, Hold h) {
        double len = l.length() * rig.scale;
        Vector3d a = new Vector3d(h.pos).fma(0.12, h.normal);
        VoxelQuery.Hit w = len < 0.05 ? null : q.raycast(a, o.fwd, len);
        if (w == null) return h;
        Vector3d back = new Vector3d(a).fma(w.dist - len, o.fwd), down = new Vector3d(h.normal).negate();
        if (q.segmentClear(a, back) && q.raycast(back, down, 0.2) != null) h.pos.fma(w.dist - len, o.fwd);
        return h;
    }

    /** not on the very rim of a block */
    private Hold edge(Hold h) {
        Vector3d a = new Vector3d(h.normal).cross(Math.abs(h.normal.y) > 0.5 ? new Vector3d(1, 0, 0) : new Vector3d(0, 1, 0)).normalize(), b = new Vector3d(h.normal).cross(a);
        Vector3d in = new Vector3d(h.normal).negate();
        for (Vector3d d : new Vector3d[]{a, b}) {
            boolean p = q.raycast(new Vector3d(h.pos).fma(0.1, d).fma(0.05, h.normal), in, 0.2) == null && !q.inside(new Vector3d(h.pos).fma(0.1, d).fma(0.05, h.normal));
            boolean m = q.raycast(new Vector3d(h.pos).fma(-0.1, d).fma(0.05, h.normal), in, 0.2) == null && !q.inside(new Vector3d(h.pos).fma(-0.1, d).fma(0.05, h.normal));
            if (p != m) h.pos.fma(p ? -0.08 : 0.08, d);
        }
        return h;
    }

    /** a free arm leans on a wall or trunk that is close by */
    private Hold touch(CrawlRig.Limb l, Vector3d joint) {
        double reach = l.ik.reach(rig.scale) * 0.8;
        double[][] dirs = {{0.75, -0.12, 0.6}, {0.95, -0.25, 0.15}, {0.25, 0.05, 1}};
        for (double[] d : dirs) {
            Vector3d v = new Vector3d(left).mul(l.side * d[0]).fma(d[1], up).fma(d[2], fwd).normalize();
            VoxelQuery.Hit h = q.raycast(joint, v, reach);
            if (h != null && Math.abs(h.normal.dot(up)) < 0.4 && h.dist > 0.18) return edge(new Hold(h.point, h.normal));
        }
        return null;
    }

    /** bends the fingers to the surface under them, over an edge they fold down */
    private void feel(CrawlRig.Limb l, LimbState s) {
        if (s.hold == null) return;
        Quaternionf r = CrawlRig.basis(f(s.hold.normal), f(s.dir), new Quaternionf()).mul(l.toFrame);
        Vector3f wrist = rel(s.hold.pos).add(f(s.hold.normal).mul(l.sole * rig.scale));
        Vector3d in = new Vector3d(s.hold.normal).negate();
        for (int i = 0; i < l.fingers.size(); i++) {
            CrawlRig.Finger g = l.fingers.get(i);
            Vector3f k = r.transform(new Vector3f(mesh.bind[g.bones[0]]).sub(mesh.bind[l.ik.end])).mul(rig.scale).add(wrist);
            Vector3f dir = r.transform(new Vector3f(g.dir));
            float len = g.length * rig.scale;
            Vector3f tip = new Vector3f(k).add(new Vector3f(dir).mul(len));
            Vector3d a = new Vector3d(origin).add(k.x, k.y, k.z).fma(0.12, s.hold.normal), b = new Vector3d(origin).add(tip.x, tip.y, tip.z).fma(0.12, s.hold.normal);
            Vector3d out = new Vector3d(b).sub(a);
            double ol = out.length();
            VoxelQuery.Hit w = ol < 1e-3 ? null : q.raycast(a, out.div(ol), ol);
            if (w != null) { s.curlTo[i] = 0.9f; continue; } // a wall right behind: fingers climb it
            VoxelQuery.Hit d = q.raycast(b, in, 0.6);
            double plane = d == null ? 0 : new Vector3d(d.point).sub(s.hold.pos).dot(s.hold.normal);
            s.curlTo[i] = d == null ? -0.95f : (float) Math.max(-0.95, Math.min(0.9, Math.atan2(plane, len)));
        }
    }

    // ------------------------------------------------------------------ limbs

    /** how much of a limb would be inside blocks with this pole */
    private int blocked(CrawlRig.Limb l, Vector3f sh, Vector3f at, Vector3f pole, float sc) {
        Vector3f e = l.ik.elbow(sh, at, pole, sc);
        int n = 0;
        for (int i = 1; i <= 8; i++) {
            Vector3f p = i <= 4 ? new Vector3f(sh).lerp(e, i / 4f) : new Vector3f(e).lerp(at, (i - 4) / 5f);
            if (q.inside(new Vector3d(origin).add(p.x, p.y, p.z))) n += i == 4 ? 2 : 1;
        }
        return n;
    }

    /** elbows and knees stay out of blocks: when the usual side is taken they fold another way */
    private Vector3f bend(CrawlRig.Limb l, LimbState s, Vector3f sh, Vector3f at, Vector3f pole, float sc, double dt) {
        Vector3f axis = new Vector3f(at).sub(sh);
        if (axis.lengthSquared() < 1e-8f) axis.set(0, -1, 0);
        axis.normalize();
        // Carry the previous bend into the new joint plane before choosing a side.
        s.pole.fma(-axis.dot(s.pole), axis);
        if (s.pole.lengthSquared() > 1e-4f) s.pole.normalize(); else s.pole.zero();
        pole.fma(-axis.dot(pole), axis);
        if (pole.lengthSquared() < 0.025f) {
            if (s.pole.lengthSquared() > 0) pole.set(s.pole);
            else if (Math.abs(axis.y) < .9f) pole.set(0, 1, 0).cross(axis);
            else pole.set(1, 0, 0).cross(axis);
        }
        Vector3f best = pole.normalize();
        if (blocked(l, sh, at, pole, sc) > 0) {
            End o = end(l);
            Vector3f u = f(o.up), a = f(o.fwd), out = f(o.left).mul(l.side);
            float score = 1e9f;
            for (int i = 0; i < 9; i++) {
                Vector3f p = switch (i) {
                    case 0 -> new Vector3f(pole);
                    case 1 -> new Vector3f(pole).add(u);
                    case 2 -> new Vector3f(u);
                    case 3 -> new Vector3f(pole).add(new Vector3f(a).mul(1.5f));
                    case 4 -> new Vector3f(pole).sub(new Vector3f(a).mul(1.5f));
                    case 5 -> new Vector3f(a);
                    case 6 -> new Vector3f(a).negate();
                    case 7 -> new Vector3f(u).sub(out);
                    default -> new Vector3f(out).negate();
                };
                p.fma(-p.dot(axis), axis);
                if (p.lengthSquared() < 1e-4f) continue;
                p.normalize();
                float c = blocked(l, sh, at, p, sc) * 3 + i * 0.12f + (s.pole.lengthSquared() > 0 ? p.distance(s.pole) * 0.5f : 0);
                if (c < score) { score = c; best = p; }
            }
        }
        if (s.pole.lengthSquared() == 0 || dt > 0.5) s.pole.set(best);
        else {
            float angle = s.pole.angleSigned(best, axis);
            float limit = (float) (9 * dt);
            s.pole.rotateAxis(Math.max(-limit, Math.min(limit, angle)), axis.x, axis.y, axis.z).normalize();
        }
        return new Vector3f(s.pole);
    }

    private void limbsIk(double dt) {
        float sc = rig.scale;
        Vector3f gravity = new Vector3f(0, -1, 0), sh = new Vector3f();
        for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            End o = end(l);
            pose.at(l.ik.upper, sh);
            boolean free = l.hand && stance.hands < 0.5f;
            float reach = l.ik.reach(sc);

            // hanging: a pendulum that lags behind the body, walking swings it against the legs
            Vector3f want = new Vector3f(gravity).mul(0.9f).add(f(o.up).mul(-0.35f));
            if (free) {
                LimbState leg = limbs[l.index % 2 == 0 ? 3 : 2];
                float w = leg.hold == null ? 0 : (float) new Vector3d(leg.hold.pos).sub(origin).dot(fwd) / sc * 0.45f;
                want.add(f(o.fwd).mul(0.24f + 1.3f * w)).add(f(o.left).mul(l.side * 0.20f));
            } else want.add(f(o.fwd).mul(l.hand ? 0.35f : -0.25f)).add(f(o.left).mul(l.side * 0.35f));
            want.sub(f(accel).mul(0.012f)).normalize();
            if (!s.hangReady) { s.hangReady = true; s.hang.set(want); s.hangVel.zero(); }
            s.hangVel.add(new Vector3f(want).sub(s.hang).mul((float) (55 * dt))).mul((float) Math.exp(-7 * dt));
            s.hang.add(new Vector3f(s.hangVel).mul((float) dt)).normalize();
            Vector3f at = new Vector3f(sh).add(new Vector3f(s.hang).mul(reach * 0.94f));
            Vector3f back = f(o.left).mul(l.hand ? l.side : 0).add(f(l.hand ? fwd : up).mul(l.hand ? 0.2f : 1));
            Quaternionf rot = l.hand && l.up.y < 0.5f ? CrawlRig.basis(back, new Vector3f(s.hang), new Quaternionf())
                    : CrawlRig.basis(f(o.up).add(f(o.fwd).mul(0.7f)), new Vector3f(s.hang).add(f(o.fwd).mul(0.8f)), new Quaternionf());

            s.grip = approach(s.grip, s.hold == null ? 0 : 1, s.hold == null ? 9 : 16, dt);
            Vector3f n = new Vector3f(f(o.up));
            if (s.hold != null) {
                double t = s.swinging() ? s.swing : 1, k = smooth(t);
                Vector3d p = t < 1 ? swingAt(s, o, t, s.lift, new Vector3d()) : new Vector3d(s.hold.pos);
                Vector3d nn = new Vector3d(s.from.normal).lerp(s.hold.normal, k);
                if (nn.lengthSquared() < 1e-4) nn.set(s.hold.normal);
                nn.normalize();
                Vector3d ff = new Vector3d(s.dirFrom).lerp(s.dir, k);
                n.set(f(nn));
                Vector3f fd = f(ff);
                fd.fma(-fd.dot(n), n);
                if (fd.lengthSquared() < 1e-6f) fd.set(f(o.fwd)).fma(-n.dot(f(o.fwd)), n);
                if (fd.lengthSquared() < 1e-6f) fd.set(f(o.up));
                fd.normalize();
                // the heel comes off before the toes, they hang behind while it swings and point up to land
                Vector3f leg = rel(p).sub(sh);
                double roll = 0;
                if (free) roll = 0;
                else if (t < 1) roll = t < 0.45 ? 0.75 : t < 0.85 ? -0.22 : 0;
                else if (s.hold.normal.dot(o.up) > 0.5) roll = Math.max(0, Math.min(0.45, (-leg.dot(fd) / reach - 0.16) * 1.8)) + Math.max(0, Math.min(0.4, (leg.length() / reach - 0.93) * 6));
                s.pitch += (roll - s.pitch) * (1 - Math.exp(-(t < 1 ? 13 : 10) * dt));
                float cp = (float) Math.cos(s.pitch), sp = (float) Math.sin(s.pitch), ball = s.pitch > 0 ? l.ball() * sc : 0;
                Vector3f toe = new Vector3f(fd).mul(cp).fma(-sp, n), top = new Vector3f(n).mul(cp).fma(sp, fd);
                Vector3f hp = rel(p).fma(ball, fd).fma(-ball, toe).fma(l.sole * sc, top);
                if (t < 1) { // swings round the shoulder, never through it: folded at most as far as the bones allow
                    Vector3f d = new Vector3f(hp).sub(sh);
                    float dl = d.length(), least = Math.max(l.ik.near(sc) * 1.03f, 0.42f * reach), most = reach * 0.975f;
                    if (dl > most) hp.set(sh).fma(most / dl, d);
                    else if (dl < least) {
                        Vector3f out = f(o.left).mul(l.side).fma(0.08f, f(o.up)).normalize();
                        if (d.dot(out) < 0) out.fma(-d.dot(out) / dl * 1.5f, d.div(dl, new Vector3f())).normalize();
                        float ds = d.dot(out);
                        hp.fma(-ds + (float) Math.sqrt(ds * ds + least * least - dl * dl), out);
                    }
                }
                if (t < 1) { // and round a corner, not through it
                    Vector3f d = new Vector3f(hp).sub(sh);
                    float dl = d.length();
                    VoxelQuery.Hit b = dl < 1e-3f ? null : q.raycast(new Vector3d(origin).add(sh.x, sh.y, sh.z), new Vector3d(d.x / dl, d.y / dl, d.z / dl), dl);
                    if (b != null) {
                        double deep = new Vector3d(b.point).sub(new Vector3d(origin).add(hp.x, hp.y, hp.z)).dot(b.normal) + l.sole * sc;
                        if (deep > 0) hp.fma((float) (Math.min(deep, 0.6 * sc) * Math.min(1, 6 * Math.min(t, 1 - t))), f(b.normal));
                    }
                }
                s.heel.set(hp).sub(rel(s.hold.pos)).fma(-l.sole * sc, f(s.hold.normal));
                Quaternionf hr = CrawlRig.basis(top, toe, new Quaternionf());
                float g = s.grip * s.grip * (3 - 2 * s.grip);
                at.lerp(hp, g);
                rot.slerp(hr, g);
            }
            if (s.grip < 0.5f) { // a hanging hand is held out of blocks
                float len = l.length() * sc;
                Vector3f d = new Vector3f(at).sub(sh);
                float dl = d.length();
                if (dl > 1e-3f) {
                    d.div(dl);
                    VoxelQuery.Hit b = q.raycast(new Vector3d(origin).add(sh.x, sh.y, sh.z), new Vector3d(d.x, d.y, d.z), dl + len);
                    if (b != null) at.set(sh).add(d.mul((float) Math.max(l.ik.near(sc), b.dist - len)));
                }
            }
            s.reachNow = approach(s.reachNow, s.reachWeight, 7, dt);
            if (s.reach != null && s.reachNow > 0.01f) {
                s.reachPos.set(s.reach);
                Vector3f to = rel(s.reachPos), d = new Vector3f(to).sub(sh);
                if (d.length() > reach * 0.97f) to.set(sh).add(d.normalize().mul(reach * 0.97f));
                d.set(to).sub(sh).normalize();
                Vector3f palm = s.palm != null ? new Vector3f(s.palm) : f(o.up).add(f(o.left).mul(l.side * 0.5f));
                at.lerp(to, s.reachNow);
                rot.slerp(CrawlRig.basis(palm, d, new Quaternionf()), s.reachNow);
            }
            // a hand never jumps: whatever changed its mind, it leaves from where it is
            if (s.lasted && at.distance(s.last) > (12 * sc + 3 * speed) * dt + 0.04) s.rest.add(s.last).sub(at);
            if (!s.lasted) { s.lasted = true; s.rest.zero(); }
            s.last.set(at);
            at.add(s.rest);
            s.rest.mul((float) Math.exp(-11 * dt));
            if (!s.oriented) { s.orientation.set(rot); s.oriented = true; }
            float angle = 2 * (float) Math.acos(Math.min(1, Math.abs(s.orientation.dot(rot))));
            if (angle > 1e-4f) s.orientation.slerp(rot, (float) Math.min(1, 14 * dt / angle)).normalize();
            rot.set(s.orientation);
            s.at.set(at);
            rot.transform(s.up.set(0, 1, 0));
            rot.transform(s.forward.set(0, 0, 1));

            float[] pl = stance.pole[l.index / 2];
            float tight = (float) Math.max(0, Math.min(1, (narrow / sc - 0.35) / 0.5));
            Vector3f pole = f(o.left).mul(l.side * pl[0] * (0.25f + 0.75f * tight)).add(f(o.up).mul(pl[1])).add(f(o.fwd).mul(pl[2]));
            pole = bend(l, s, sh, at, pole.normalize(), sc, dt);
            l.ik.solve(pose, sh, at, pole, new Quaternionf(rot).mul(l.toFrame), sc);

            for (int i = 0; i < l.fingers.size(); i++) {
                float idle = (float) (Math.sin(time * 1.7 + i * 0.9 + l.index * 2) * 0.10 - 0.18);
                float want1 = s.hold != null && !s.swinging() ? s.curlTo[i] + l.open + (float) Math.max(0, s.pitch) : s.reachNow > 0.3f ? 0.12f + 0.2f * (float) Math.sin(time * 5 + i * 1.3) : idle;
                if (s.swinging() && s.hold != null) want1 = s.swing < 0.45 ? -0.35f : 0.28f; // drags them, then spreads them to land
                s.curl[i] = approach(s.curl[i], want1, 11 + i * 2.5, dt);
                bend(l, i, s.curl[i]);
            }
        }
    }

    /** lifts (+) or folds (-) a finger, spread over its joints */
    protected void bend(CrawlRig.Limb l, int finger, float a) {
        CrawlRig.Finger g = l.fingers.get(finger);
        float[] share = a < 0 ? new float[]{0.35f, 0.4f, 0.45f} : new float[]{0.95f, -0.1f, 0.15f};
        for (int j = 0; j < g.bones.length; j++) pose.rot[g.bones[j]].rotateAxis(a * share[Math.min(j, 2)], g.axis);
    }

    private void dangle(double dt, boolean snap) {
        if (rig.dangles.isEmpty()) return;
        pose.solve(root);
        for (int i = 0; i < springs.length; i++) {
            CrawlRig.Dangle d = rig.dangles.get(i);
            Spring s = springs[i];
            Quaternionf base = pose.world[mesh.parent[d.bone]].getUnnormalizedRotation(new Quaternionf()).mul(pose.rot[d.bone]);
            Vector3f rest = base.transform(new Vector3f(d.rest));
            Vector3f want = new Vector3f(rest).lerp(new Vector3f(0, -1, 0).sub(f(accel).mul(0.02f)).sub(f(vel).mul(0.05f)), d.weight);
            if (want.lengthSquared() < 1e-4f) want.set(rest);
            want.normalize();
            if (!s.ready || snap) { s.ready = true; s.dir.set(want); s.vel.zero(); }
            s.vel.add(new Vector3f(want).sub(s.dir).mul((float) (d.spring * dt))).mul((float) Math.exp(-d.damping * dt));
            s.dir.add(new Vector3f(s.vel).mul((float) dt)).normalize();
            float a = rest.angle(s.dir);
            if (a > 1e-3f) {
                Vector3f axis = new Vector3f(rest).cross(s.dir);
                if (axis.lengthSquared() > 1e-8f) pose.twist(d.bone, new Quaternionf().fromAxisAngleRad(axis.normalize(), Math.min(a, d.maxAngle)));
            }
            pose.solve(root);
        }
    }

    // ------------------------------------------------------------------ small things

    protected static double smooth(double t) { return t <= 0 ? 0 : t >= 1 ? 1 : t * t * (3 - 2 * t); }

    protected static Vector3f f(Vector3d v) { return new Vector3f((float) v.x, (float) v.y, (float) v.z); }

    /** world point relative to the middle of the body */
    protected Vector3f rel(Vector3d p) { return new Vector3f((float) (p.x - origin.x), (float) (p.y - origin.y), (float) (p.z - origin.z)); }

    public List<CrawlRig.Limb> rigLimbs() { return rig.limbs; }

    /** test tools: one line with the state of this frame; time, body, chest, hips, head, then per limb shoulder, elbow, hand, hold, swing, grip */
    public String trace() {
        StringBuilder b = new StringBuilder(400);
        b.append(String.format(java.util.Locale.ROOT, "%.4f", time));
        trace(b, origin); trace(b, up); trace(b, fwd); trace(b, world(rig.spine[2])); trace(b, world(rig.pelvis)); trace(b, world(rig.neck[rig.neck.length - 1]));
        for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            trace(b, world(l.ik.upper)); trace(b, world(l.ik.lower)); trace(b, world(l.ik.end));
            trace(b, s.hold == null ? new Vector3d(Double.NaN) : s.hold.pos);
            b.append(String.format(java.util.Locale.ROOT, ",%.3f,%.3f", s.swing, s.grip));
        }
        return b.toString();
    }

    private static void trace(StringBuilder b, Vector3d v) { b.append(String.format(java.util.Locale.ROOT, ",%.4f,%.4f,%.4f", v.x, v.y, v.z)); }

    /** test tools: distance of every planted limb from its surface, blocks; NaN when it hangs or swings */
    public double[] gripErrors() {
        double[] r = new double[limbs.length];
        for (CrawlRig.Limb l : rig.limbs) {
            LimbState s = limbs[l.index];
            r[l.index] = s.hold == null || s.swinging() || s.grip < 0.95 || time - s.reachedAt < 0.5 ? Double.NaN
                    : world(l.ik.end).distance(new Vector3d(s.hold.pos).fma(l.sole * rig.scale, s.hold.normal));
        }
        return r;
    }
}

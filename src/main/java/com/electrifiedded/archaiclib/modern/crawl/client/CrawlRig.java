package com.electrifiedded.archaiclib.modern.crawl.client;

import com.electrifiedded.archaiclib.modern.mesh.IksmMesh;
import com.electrifiedded.archaiclib.modern.mesh.TwoBoneIk;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Tells {@link CrawlVisual} what the bones of a mesh are for: spine, neck, limbs with their fingers, things that
 * dangle. Four limbs in the order front left, front right, hind left, hind right (more pairs are allowed).
 */
@SideOnly(Side.CLIENT)
public final class CrawlRig {
    public final IksmMesh mesh;
    public final float scale;
    public int root, pelvis;
    /** bent by {@link Stance#spine}, from the hips to the head */
    public int[] spine;
    /** last bones of the spine that turn to what it looks at, and their share */
    public int[] neck;
    public float[] neckShare;
    /** way of the body during one cycle of steps, in model units: at a creep, added per unit/s of speed, and the longest way over a standing foot */
    public float stride = 0.75f, strideGain = 0.5f, maxStride = 1.1f;
    /** units/s where it starts to move diagonal limbs together */
    public float trotFrom = 1.1f;
    /** hands and feet turned out, sine */
    public float splay = 0.12f;
    public final List<Limb> limbs = new ArrayList<>();
    public final List<Dangle> dangles = new ArrayList<>();

    public CrawlRig(IksmMesh mesh, float scale) { this.mesh = mesh; this.scale = scale; }

    public static final class Finger {
        public int[] bones;
        /** rest direction and length from knuckle to tip, axis that lifts the tip */
        public Vector3f dir, axis;
        public float length;
    }

    public final class Limb {
        public int index, group;
        /** +1 left, -1 right */
        public float side;
        /** front limb: may hang free when the stance says so */
        public boolean hand;
        public TwoBoneIk ik;
        /** rest directions of the hand: away from the surface it is put on, and along the fingers */
        public Vector3f up, forward;
        /** height of the wrist or ankle over the surface when planted */
        public float sole;
        public final List<Finger> fingers = new ArrayList<>();
        /** takes a rest direction of the hand to its frame (up = Y, forward = Z) */
        public final Quaternionf toFrame = new Quaternionf();

        public Limb frame(float ux, float uy, float uz, float fx, float fy, float fz, float sole) {
            up = new Vector3f(ux, uy, uz).normalize();
            forward = new Vector3f(fx, fy, fz).normalize();
            this.sole = sole;
            basis(up, forward, toFrame).conjugate();
            return this;
        }

        /** added bend of all fingers while the hand is on a surface (a hand sculpted relaxed has to open) */
        public float open;

        /** a single bone that bends, like the toes of a foot */
        public Limb toes(String bone, float x, float y, float z, float length) {
            Finger f = new Finger();
            f.bones = new int[]{mesh.node(bone)};
            f.dir = new Vector3f(x, y, z).normalize();
            f.length = length;
            f.axis = new Vector3f(f.dir).cross(up).normalize();
            fingers.add(f);
            return this;
        }

        /** from the wrist or ankle to the longest tip */
        public float length() {
            float m = 0;
            for (Finger f : fingers) m = Math.max(m, mesh.bind[f.bones[0]].distance(mesh.bind[ik.end]) + f.length);
            return m;
        }

        private float ball = -1;

        /** from the wrist or ankle ahead to the knuckles it rolls over */
        public float ball() {
            if (ball < 0) {
                ball = 0;
                for (Finger f : fingers) ball += Math.max(0, new Vector3f(mesh.bind[f.bones[0]]).sub(mesh.bind[ik.end]).dot(forward)) / fingers.size();
            }
            return ball;
        }

        public Limb open(float a) { open = a; return this; }

        public Limb finger(String... bones) {
            Finger f = new Finger();
            f.bones = new int[bones.length];
            for (int i = 0; i < bones.length; i++) f.bones[i] = mesh.node(bones[i]);
            Vector3f a = mesh.bind[f.bones[0]], b = mesh.bind[f.bones[bones.length - 1]];
            f.dir = new Vector3f(b).sub(a);
            f.length = f.dir.length() * 1.4f;
            f.dir.normalize();
            f.axis = new Vector3f(f.dir).cross(up).normalize();
            fingers.add(f);
            return this;
        }
    }

    public Limb limb(boolean hand, float side, int group, String upper, String lower, String end) {
        Limb l = new Limb();
        l.index = limbs.size(); l.hand = hand; l.side = side; l.group = group;
        l.ik = new TwoBoneIk(mesh, mesh.node(upper), mesh.node(lower), mesh.node(end));
        limbs.add(l);
        return l;
    }

    /** a bone that hangs: hair, a sack, rags. It falls towards the ground whichever way the body is turned. */
    public static final class Dangle {
        public int bone;
        public Vector3f rest;
        /** 0 = stiff, 1 = hangs straight down */
        public float weight;
        public float maxAngle, spring, damping;
    }

    public Dangle dangle(String bone, float x, float y, float z, float weight, float maxAngle, float spring, float damping) {
        Dangle d = new Dangle();
        d.bone = mesh.node(bone); d.rest = new Vector3f(x, y, z).normalize();
        d.weight = weight; d.maxAngle = maxAngle; d.spring = spring; d.damping = damping;
        dangles.add(d);
        return d;
    }

    public int[] nodes(String... names) {
        int[] r = new int[names.length];
        for (int i = 0; i < r.length; i++) r[i] = mesh.node(names[i]);
        return r;
    }

    /** rotation that takes Y to up and Z to forward (made square to up) */
    public static Quaternionf basis(Vector3f up, Vector3f forward, Quaternionf out) {
        Vector3f u = new Vector3f(up).normalize(), f = new Vector3f(forward);
        f.sub(new Vector3f(u).mul(f.dot(u)));
        if (f.lengthSquared() < 1e-8f) f.set(u.y, u.z, u.x).sub(new Vector3f(u).mul(u.dot(u.y, u.z, u.x)));
        f.normalize();
        Vector3f x = new Vector3f(u).cross(f);
        return out.setFromNormalized(new org.joml.Matrix3f(x.x, x.y, x.z, u.x, u.y, u.z, f.x, f.y, f.z));
    }

    /**
     * How the body is held, in model units: hips, bend of the spine, where the limbs want to stand and where
     * elbows and knees point. Limb values are given for the left side and mirrored.
     */
    public static final class Stance {
        public final float height, pelvisY, pelvisZ, pitch;
        public final float[] spine;
        /** x out, z ahead of the middle, per pair */
        public final float[][] home, pole;
        /** 1 = walks on its hands, 0 = arms free */
        public final float hands;

        public Stance(float height, float pelvisY, float pelvisZ, float pitch, float hands, float[] spine, float[][] home, float[][] pole) {
            this.height = height; this.pelvisY = pelvisY; this.pelvisZ = pelvisZ; this.pitch = pitch; this.hands = hands;
            this.spine = spine; this.home = home; this.pole = pole;
        }

        public static Stance mix(Stance a, Stance b, float k) {
            if (k <= 0) return a;
            if (k >= 1) return b;
            return new Stance(m(a.height, b.height, k), m(a.pelvisY, b.pelvisY, k), m(a.pelvisZ, b.pelvisZ, k), m(a.pitch, b.pitch, k), m(a.hands, b.hands, k),
                    m(a.spine, b.spine, k), new float[][]{m(a.home[0], b.home[0], k), m(a.home[1], b.home[1], k)},
                    new float[][]{m(a.pole[0], b.pole[0], k), m(a.pole[1], b.pole[1], k)});
        }

        private static float m(float a, float b, float k) { return a + (b - a) * k; }

        private static float[] m(float[] a, float[] b, float k) {
            float[] r = new float[a.length];
            for (int i = 0; i < r.length; i++) r[i] = m(a[i], b[i], k);
            return r;
        }
    }
}

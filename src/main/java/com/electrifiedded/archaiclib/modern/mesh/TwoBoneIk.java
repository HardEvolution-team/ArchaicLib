package com.electrifiedded.archaiclib.modern.mesh;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Shoulder - elbow - hand (hip - knee - foot) solver: bends the two bones so that the third node lands on a target,
 * the middle joint pointing to a pole. Works from the bind pose, so bones may rest in any direction.
 */
public final class TwoBoneIk {
    public final int upper, lower, end;
    public final float l1, l2;
    private final Matrix3f bindUpper, bindLower;

    public TwoBoneIk(IksmMesh mesh, int upper, int lower, int end) {
        this.upper = upper; this.lower = lower; this.end = end;
        Vector3f a = new Vector3f(mesh.bind[lower]).sub(mesh.bind[upper]), b = new Vector3f(mesh.bind[end]).sub(mesh.bind[lower]);
        l1 = a.length(); l2 = b.length();
        Vector3f n = new Vector3f(a).cross(b);
        if (n.lengthSquared() < 1e-8f) n.set(1, 0, 0);
        n.normalize();
        bindUpper = frame(a.div(l1), n).transpose();
        bindLower = frame(b.div(l2), n).transpose();
    }

    /** a limb with bones of different length cannot bring its end closer than this */
    public float near(float scale) { return Math.abs(l1 - l2) * 1.02f * scale; }

    public float reach(float scale) { return (l1 + l2) * scale; }

    /** orthonormal frame with columns d, n, d x n */
    private static Matrix3f frame(Vector3f d, Vector3f n) {
        Vector3f c = new Vector3f(d).cross(n);
        return new Matrix3f(d.x, d.y, d.z, n.x, n.y, n.z, c.x, c.y, c.z);
    }

    /** where the middle joint would end up with this pole */
    public Vector3f elbow(Vector3f shoulder, Vector3f target, Vector3f pole, float scale) {
        float a = l1 * scale, b = l2 * scale;
        Vector3f d = new Vector3f(target).sub(shoulder);
        float len = d.length();
        if (len < 1e-4f) { d.set(0, -1e-4f, 0); len = 1e-4f; }
        d.div(len);
        float dist = Math.max(Math.abs(a - b) * 1.02f, Math.min((a + b) * .998f, len));
        Vector3f p = new Vector3f(pole).sub(new Vector3f(d).mul(pole.dot(d)));
        if (p.lengthSquared() < 1e-6f) p.set(d.y, d.z, d.x).sub(new Vector3f(d).mul(d.dot(d.y, d.z, d.x)));
        float cos = (a * a + dist * dist - b * b) / (2 * a * dist), sin = (float) Math.sqrt(Math.max(0, 1 - cos * cos));
        return new Vector3f(shoulder).add(d.mul(a * cos)).add(p.normalize().mul(a * sin));
    }

    /**
     * @param shoulder where the upper node is now
     * @param target   where the end node should be; pulled closer when out of reach
     * @param pole     direction (not a point) the middle joint points to
     * @param endRot   finished rotation of the end node
     */
    public void solve(IksmPose pose, Vector3f shoulder, Vector3f target, Vector3f pole, Quaternionf endRot, float scale) {
        float a = l1 * scale, b = l2 * scale;
        Vector3f d = new Vector3f(target).sub(shoulder);
        float len = d.length();
        if (len < 1e-4f) { d.set(0, -1e-4f, 0); len = 1e-4f; }
        d.div(len);
        float dist = Math.max(Math.abs(a - b) * 1.02f, Math.min((a + b) * .998f, len));
        Vector3f p = new Vector3f(pole);
        p.sub(new Vector3f(d).mul(pole.dot(d)));
        if (p.lengthSquared() < 1e-6f) p.set(d.y, d.z, d.x).sub(new Vector3f(d).mul(d.dot(d.y, d.z, d.x)));
        p.normalize();
        float cos = (a * a + dist * dist - b * b) / (2 * a * dist), sin = (float) Math.sqrt(Math.max(0, 1 - cos * cos));
        Vector3f elbow = new Vector3f(shoulder).add(new Vector3f(d).mul(a * cos)).add(new Vector3f(p).mul(a * sin));
        Vector3f hand = new Vector3f(shoulder).add(new Vector3f(d).mul(dist));
        Vector3f u = new Vector3f(elbow).sub(shoulder).normalize(), v = new Vector3f(hand).sub(elbow).normalize();
        Vector3f n = new Vector3f(u).cross(v);
        if (n.lengthSquared() < 1e-8f) n.set(p).cross(d);
        n.normalize();
        pose.pin(upper, bone(frame(u, n).mul(bindUpper), shoulder, scale));
        pose.pin(lower, bone(frame(v, n).mul(bindLower), elbow, scale));
        pose.pin(end, new Matrix4f().translationRotateScale(hand, endRot, scale));
    }

    private static Matrix4f bone(Matrix3f r, Vector3f at, float scale) {
        return new Matrix4f().set(r).setTranslation(at).scale(scale);
    }
}

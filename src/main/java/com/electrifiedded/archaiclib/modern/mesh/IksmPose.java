package com.electrifiedded.archaiclib.modern.mesh;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A pose of an {@link IksmMesh}: per node an added rotation, offset and scale on top of the rest transform, plus
 * nodes pinned to a finished matrix (IK results). {@link #solve} turns it into node matrices for
 * {@link IksmMesh#skin}.
 */
public final class IksmPose {
    public final IksmMesh mesh;
    public final Quaternionf[] rot;
    public final Vector3f[] offset, scale;
    public final Matrix4f[] world;
    private final boolean[] pinned;

    public IksmPose(IksmMesh mesh) {
        this.mesh = mesh;
        int n = mesh.names.length;
        rot = new Quaternionf[n]; offset = new Vector3f[n]; scale = new Vector3f[n]; world = new Matrix4f[n];
        pinned = new boolean[n];
        for (int i = 0; i < n; i++) {
            rot[i] = new Quaternionf(); offset[i] = new Vector3f(); scale[i] = new Vector3f(1); world[i] = new Matrix4f();
        }
    }

    public void reset() {
        for (int i = 0; i < rot.length; i++) {
            rot[i].identity(); offset[i].zero(); scale[i].set(1); pinned[i] = false;
        }
    }

    /** adds a rotation (radians): +x nods down, +y turns to its left, +z leans to its right */
    public void turn(int node, float x, float y, float z) {
        if (node >= 0) rot[node].rotateYXZ(y, x, z);
    }

    /** fixes a node's matrix until the next {@link #reset}; its children follow it */
    public void pin(int node, Matrix4f m) { world[node].set(m); pinned[node] = true; }

    public void solve(Matrix4f root) {
        for (int i : mesh.order) {
            if (pinned[i]) continue;
            int p = mesh.parent[i];
            Vector3f t = mesh.restT[i], o = offset[i], s = mesh.restS[i], k = scale[i];
            world[i].set(p < 0 ? root : world[p]).translate(t.x + o.x, t.y + o.y, t.z + o.z)
                    .rotate(mesh.restR[i]).rotate(rot[i]).scale(s.x * k.x, s.y * k.y, s.z * k.z);
        }
    }

    /**
     * Turns a node by a world space rotation (as if its joint was twisted by hand). Uses the matrices of the last
     * {@link #solve}; solve again to see it in the children.
     */
    public void twist(int node, Quaternionf q) {
        int p = mesh.parent[node];
        Quaternionf base = p < 0 ? new Quaternionf() : world[p].getUnnormalizedRotation(new Quaternionf());
        base.mul(mesh.restR[node]);
        rot[node].premul(new Quaternionf(base).conjugate().mul(q).mul(base));
    }

    public Vector3f at(int node, Vector3f out) { return world[node].getTranslation(out); }
}

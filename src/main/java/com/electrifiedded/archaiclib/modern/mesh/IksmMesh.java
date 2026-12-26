package com.electrifiedded.archaiclib.modern.mesh;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * A skinned triangle mesh with a skeleton, read from an {@code .iksm} file. Big endian layout:
 * <pre>
 * "IKSM" int version
 * int nodes  { short len, utf8 name, int parent (-1 = root), float t[3], q[4] xyzw, s[3] }   rest transform, local
 * int joints { int node, float inverseBind[16] column major }
 * int verts  { float pos[3], normal[3], uv[2], ubyte joint[4], float weight[4] }
 * int indices{ int }                                                                       triangles
 * </pre>
 * Units are blocks, Y up, the model faces +Z and its left is +X. No GL here, safe on a server.
 * One instance is shared by every entity of a kind; {@link #skin} reuses its output arrays (render thread only).
 */
public final class IksmMesh {
    public final String[] names;
    public final int[] parent;
    public final Vector3f[] restT, restS;
    public final Quaternionf[] restR;
    /** parents before children */
    public final int[] order;
    /** node origins in model space at rest */
    public final Vector3f[] bind;
    public final float[] uv;
    public final int[] indices;
    /** last {@link #skin} result, xyz triples */
    public final float[] outPos, outNrm;

    private final Map<String, Integer> byName = new HashMap<>();
    private final int[] jointNode;
    private final Matrix4f[] inverseBind;
    private final float[] pos, nrm, weight;
    private final int[] influenceEnd, influenceJoint;
    private final float[] palette;
    private final Matrix4f tmp = new Matrix4f();

    public static IksmMesh read(InputStream raw) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(raw, 1 << 16))) {
            return new IksmMesh(in);
        }
    }

    private IksmMesh(DataInputStream in) throws IOException {
        if (in.readInt() != 0x494B534D) throw new IOException("not an IKSM file");
        int version = in.readInt();
        if (version != 1) throw new IOException("unsupported IKSM version " + version);

        int n = count(in, 4096);
        names = new String[n];
        parent = new int[n];
        restT = new Vector3f[n]; restS = new Vector3f[n]; restR = new Quaternionf[n];
        for (int i = 0; i < n; i++) {
            byte[] s = new byte[in.readUnsignedShort()];
            in.readFully(s);
            names[i] = new String(s, StandardCharsets.UTF_8);
            byName.put(names[i], i);
            parent[i] = in.readInt();
            restT[i] = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
            restR[i] = new Quaternionf(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
            restS[i] = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
        }
        order = sorted(parent);
        Matrix4f[] w = new Matrix4f[n];
        bind = new Vector3f[n];
        for (int i : order) {
            w[i] = parent[i] < 0 ? new Matrix4f() : new Matrix4f(w[parent[i]]);
            w[i].translate(restT[i]).rotate(restR[i]).scale(restS[i]);
            bind[i] = w[i].getTranslation(new Vector3f());
        }

        int joints = count(in, 256);
        jointNode = new int[joints];
        inverseBind = new Matrix4f[joints];
        float[] m = new float[16];
        for (int j = 0; j < joints; j++) {
            jointNode[j] = in.readInt();
            for (int k = 0; k < 16; k++) m[k] = in.readFloat();
            inverseBind[j] = new Matrix4f().set(m);
        }
        palette = new float[joints * 12];

        int verts = count(in, 1 << 20);
        pos = new float[verts * 3]; nrm = new float[verts * 3]; uv = new float[verts * 2];
        outPos = new float[verts * 3]; outNrm = new float[verts * 3];
        influenceEnd = new int[verts];
        int[] ij = new int[verts * 4];
        float[] iw = new float[verts * 4];
        int used = 0;
        for (int v = 0; v < verts; v++) {
            for (int k = 0; k < 3; k++) pos[v * 3 + k] = in.readFloat();
            for (int k = 0; k < 3; k++) nrm[v * 3 + k] = in.readFloat();
            uv[v * 2] = in.readFloat(); uv[v * 2 + 1] = in.readFloat();
            int packed = in.readInt();
            for (int k = 0; k < 4; k++) {
                float x = in.readFloat();
                if (x <= 0) continue;
                ij[used] = (packed >>> 24 - 8 * k & 255) * 12;
                iw[used++] = x;
            }
            influenceEnd[v] = used;
        }
        influenceJoint = Arrays.copyOf(ij, used);
        weight = Arrays.copyOf(iw, used);
        indices = new int[count(in, 1 << 23)];
        for (int i = 0; i < indices.length; i++) indices[i] = in.readInt();
    }

    private static int count(DataInputStream in, int max) throws IOException {
        int c = in.readInt();
        if (c < 0 || c > max) throw new IOException("bad IKSM count " + c);
        return c;
    }

    private static int[] sorted(int[] parent) throws IOException {
        int[] out = new int[parent.length];
        boolean[] done = new boolean[parent.length];
        int k = 0;
        while (k < out.length) {
            int before = k;
            for (int i = 0; i < parent.length; i++)
                if (!done[i] && (parent[i] < 0 || done[parent[i]])) { done[i] = true; out[k++] = i; }
            if (k == before) throw new IOException("IKSM skeleton has a loop");
        }
        return out;
    }

    /** the node that moves a vertex most */
    public int nodeOf(int v) {
        int best = -1;
        for (int i = v == 0 ? 0 : influenceEnd[v - 1]; i < influenceEnd[v]; i++) if (best < 0 || weight[i] > weight[best]) best = i;
        return best < 0 ? 0 : jointNode[influenceJoint[best] / 12];
    }

    public int vertices() { return influenceEnd.length; }

    /** node index, or -1 */
    public int find(String name) { return byName.getOrDefault(name, -1); }

    /** node index; a typo in a rig fails loudly */
    public int node(String name) {
        Integer i = byName.get(name);
        if (i == null) throw new IllegalArgumentException("no bone " + name);
        return i;
    }

    /** Deforms the mesh by the node matrices of a pose into {@link #outPos} / {@link #outNrm}. */
    public void skin(Matrix4f[] nodes) {
        float[] p = palette;
        for (int j = 0, o = 0; j < jointNode.length; j++, o += 12) {
            nodes[jointNode[j]].mul(inverseBind[j], tmp);
            p[o] = tmp.m00(); p[o + 1] = tmp.m01(); p[o + 2] = tmp.m02();
            p[o + 3] = tmp.m10(); p[o + 4] = tmp.m11(); p[o + 5] = tmp.m12();
            p[o + 6] = tmp.m20(); p[o + 7] = tmp.m21(); p[o + 8] = tmp.m22();
            p[o + 9] = tmp.m30(); p[o + 10] = tmp.m31(); p[o + 11] = tmp.m32();
        }
        float[] b = new float[12];
        for (int v = 0, i = 0; v < influenceEnd.length; v++) {
            int end = influenceEnd[v], a = v * 3;
            Arrays.fill(b, 0);
            for (; i < end; i++) {
                int o = influenceJoint[i];
                float w = weight[i];
                for (int k = 0; k < 12; k++) b[k] += w * p[o + k];
            }
            float x = pos[a], y = pos[a + 1], z = pos[a + 2];
            outPos[a] = b[0] * x + b[3] * y + b[6] * z + b[9];
            outPos[a + 1] = b[1] * x + b[4] * y + b[7] * z + b[10];
            outPos[a + 2] = b[2] * x + b[5] * y + b[8] * z + b[11];
            x = nrm[a]; y = nrm[a + 1]; z = nrm[a + 2];
            float nx = b[0] * x + b[3] * y + b[6] * z, ny = b[1] * x + b[4] * y + b[7] * z, nz = b[2] * x + b[5] * y + b[8] * z;
            float l = nx * nx + ny * ny + nz * nz;
            l = l > 1e-12f ? (float) (1 / Math.sqrt(l)) : 0;
            outNrm[a] = nx * l; outNrm[a + 1] = ny * l; outNrm[a + 2] = nz * l;
        }
    }
}

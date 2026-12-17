package com.electrifiedded.archaiclib.modern.geo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bedrock / GeckoLib geometry (".geo.json", format 1.12.0+) parsed into GeckoLib's render space:
 * X is mirrored (x' = -x), bone/cube rotations become (-rx, -ry, rz) radians, applied Z then Y then X.
 * Cubes are baked to quads (cube rotation + inflate applied) in bone space, units = pixels.
 * Pure data: rendering lives in client.GeoRenderer.
 */
public final class GeoModel {
    public final String id;
    public final int texWidth, texHeight;
    public final Bone[] bones;          // parents always before children
    public final int[] roots;
    private final Map<String, Integer> index = new HashMap<>();
    /** opaque per-renderer cache (display lists etc.) */
    public Object renderCache;

    public static final class Bone {
        public final String name;
        public final int index, parent;
        public final float pivotX, pivotY, pivotZ;      // pixels, mirrored
        public final float rotX, rotY, rotZ;            // rest rotation, radians, GeckoLib signs
        public int[] children = new int[0];
        /** quads: 4 vertices * (x,y,z,u,v) + normal(3) = 23 floats per quad */
        public final float[] quads;
        public final int quadCount;
        public boolean hiddenByDefault;

        Bone(String name, int index, int parent, float[] pivot, float[] rot, float[] quads, int quadCount) {
            this.name = name; this.index = index; this.parent = parent;
            pivotX = pivot[0]; pivotY = pivot[1]; pivotZ = pivot[2];
            rotX = rot[0]; rotY = rot[1]; rotZ = rot[2];
            this.quads = quads; this.quadCount = quadCount;
        }
    }

    public static final int QUAD_FLOATS = 23;

    private GeoModel(String id, int tw, int th, List<Bone> list) {
        this.id = id; texWidth = tw; texHeight = th;
        bones = list.toArray(new Bone[0]);
        List<Integer> r = new ArrayList<>();
        Map<Integer, List<Integer>> ch = new HashMap<>();
        for (Bone b : bones) {
            index.put(b.name, b.index);
            if (b.parent < 0) r.add(b.index); else ch.computeIfAbsent(b.parent, k -> new ArrayList<>()).add(b.index);
        }
        for (Map.Entry<Integer, List<Integer>> e : ch.entrySet()) bones[e.getKey()].children = e.getValue().stream().mapToInt(Integer::intValue).toArray();
        roots = r.stream().mapToInt(Integer::intValue).toArray();
    }

    public int boneIndex(String name) { Integer i = index.get(name); return i == null ? -1 : i; }
    public Bone bone(String name) { int i = boneIndex(name); return i < 0 ? null : bones[i]; }

    // ------------------------------------------------------------------ parsing

    public static GeoModel parse(String id, String json) {
        JsonObject root = new JsonParser().parse(json).getAsJsonObject();
        JsonObject geo;
        if (root.has("minecraft:geometry")) geo = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        else { // 1.8.0 format: "geometry.name": {...}
            geo = null;
            for (Map.Entry<String, JsonElement> e : root.entrySet()) if (e.getKey().startsWith("geometry.")) { geo = e.getValue().getAsJsonObject(); break; }
            if (geo == null) throw new IllegalArgumentException("no geometry in " + id);
        }
        JsonObject desc = geo.has("description") ? geo.getAsJsonObject("description") : geo;
        int tw = desc.has("texture_width") ? desc.get("texture_width").getAsInt() : 64;
        int th = desc.has("texture_height") ? desc.get("texture_height").getAsInt() : 64;

        JsonArray jb = geo.has("bones") ? geo.getAsJsonArray("bones") : new JsonArray();
        // order: parents first
        List<JsonObject> pending = new ArrayList<>();
        for (JsonElement e : jb) pending.add(e.getAsJsonObject());
        Map<String, Integer> placed = new HashMap<>();
        List<Bone> out = new ArrayList<>();
        int guard = 0;
        while (!pending.isEmpty() && guard++ < 10000) {
            boolean progress = false;
            for (int i = 0; i < pending.size(); i++) {
                JsonObject b = pending.get(i);
                String parent = b.has("parent") ? b.get("parent").getAsString() : null;
                if (parent != null && !placed.containsKey(parent)) {
                    boolean exists = false;
                    for (JsonObject o : pending) if (o.get("name").getAsString().equals(parent)) { exists = true; break; }
                    if (exists) continue;
                    parent = null; // dangling parent -> root
                }
                String name = b.get("name").getAsString();
                int idx = out.size();
                float[] pivot = vec(b, "pivot", 0);
                pivot[0] = -pivot[0];
                float[] rot = vec(b, "rotation", 0);
                float[] r = {(float) Math.toRadians(-rot[0]), (float) Math.toRadians(-rot[1]), (float) Math.toRadians(rot[2])};
                List<float[]> quads = new ArrayList<>();
                if (b.has("cubes")) for (JsonElement c : b.getAsJsonArray("cubes")) bakeCube(c.getAsJsonObject(), tw, th,
                        b.has("mirror") && b.get("mirror").getAsBoolean(), quads);
                float[] flat = new float[quads.size() * QUAD_FLOATS];
                for (int q = 0; q < quads.size(); q++) System.arraycopy(quads.get(q), 0, flat, q * QUAD_FLOATS, QUAD_FLOATS);
                Bone bone = new Bone(name, idx, parent == null ? -1 : placed.get(parent), pivot, r, flat, quads.size());
                bone.hiddenByDefault = b.has("neverRender") && b.get("neverRender").getAsBoolean();
                out.add(bone);
                placed.put(name, idx);
                pending.remove(i--);
                progress = true;
            }
            if (!progress) break;
        }
        return new GeoModel(id, tw, th, out);
    }

    private static float[] vec(JsonObject o, String key, float def) {
        float[] v = {def, def, def};
        if (o.has(key) && o.get(key).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(key);
            for (int i = 0; i < 3 && i < a.size(); i++) v[i] = a.get(i).getAsFloat();
        }
        return v;
    }

    // face order for uv arrays
    private static final int WEST = 0, EAST = 1, NORTH = 2, SOUTH = 3, UP = 4, DOWN = 5;
    private static final String[] FACE_NAMES = {"west", "east", "north", "south", "up", "down"};

    private static void bakeCube(JsonObject c, int tw, int th, boolean boneMirror, List<float[]> out) {
        float[] origin = vec(c, "origin", 0), size = vec(c, "size", 0);
        float inflate = c.has("inflate") ? c.get("inflate").getAsFloat() : 0;
        boolean mirror = c.has("mirror") ? c.get("mirror").getAsBoolean() : boneMirror;
        float w = size[0], h = size[1], d = size[2];
        // GeckoLib: mirrored X
        float x0 = -(origin[0] + w) - inflate, y0 = origin[1] - inflate, z0 = origin[2] - inflate;
        float x1 = -(origin[0]) + inflate, y1 = origin[1] + h + inflate, z1 = origin[2] + d + inflate;

        // uv rect per face: u, v, uSize, vSize (null = no face)
        float[][] uv = new float[6][];
        JsonElement juv = c.get("uv");
        if (juv != null && juv.isJsonObject()) {
            JsonObject f = juv.getAsJsonObject();
            for (int i = 0; i < 6; i++) {
                if (!f.has(FACE_NAMES[i])) continue;
                JsonObject fo = f.getAsJsonObject(FACE_NAMES[i]);
                float[] p = vec2(fo, "uv"), s = vec2(fo, "uv_size");
                uv[i] = new float[]{p[0], p[1], s[0], s[1]};
            }
        } else {
            float u = 0, v = 0;
            if (juv != null && juv.isJsonArray()) { u = juv.getAsJsonArray().get(0).getAsFloat(); v = juv.getAsJsonArray().get(1).getAsFloat(); }
            float fw = (float) Math.floor(w), fh = (float) Math.floor(h), fd = (float) Math.floor(d);
            uv[EAST] = new float[]{u, v + fd, fd, fh};
            uv[NORTH] = new float[]{u + fd, v + fd, fw, fh};
            uv[WEST] = new float[]{u + fd + fw, v + fd, fd, fh};
            uv[SOUTH] = new float[]{u + fd * 2 + fw, v + fd, fw, fh};
            uv[UP] = new float[]{u + fd, v, fw, fd};
            uv[DOWN] = new float[]{u + fd + fw, v + fd, fw, -fd};
            if (mirror) {
                float[] t = uv[EAST]; uv[EAST] = uv[WEST]; uv[WEST] = t;
                for (float[] r : uv) { r[0] += r[2]; r[2] = -r[2]; }
            }
        }

        float[] P1 = {x0, y0, z0}, P2 = {x0, y0, z1}, P3 = {x0, y1, z0}, P4 = {x0, y1, z1};
        float[] P5 = {x1, y0, z0}, P6 = {x1, y0, z1}, P7 = {x1, y1, z0}, P8 = {x1, y1, z1};
        float[][][] faces = new float[6][][];
        faces[WEST] = new float[][]{P4, P3, P1, P2};
        faces[EAST] = new float[][]{P7, P8, P6, P5};
        faces[NORTH] = new float[][]{P3, P7, P5, P1};
        faces[SOUTH] = new float[][]{P8, P4, P2, P6};
        faces[UP] = new float[][]{P4, P8, P7, P3};
        faces[DOWN] = new float[][]{P1, P5, P6, P2};

        // cube rotation around its pivot (pivot mirrored, rotation -x,-y,z)
        float[] pv = vec(c, "pivot", 0); pv[0] = -pv[0];
        float[] rr = vec(c, "rotation", 0);
        double rx = Math.toRadians(-rr[0]), ry = Math.toRadians(-rr[1]), rz = Math.toRadians(rr[2]);
        boolean rotated = rx != 0 || ry != 0 || rz != 0;

        for (int f = 0; f < 6; f++) {
            if (uv[f] == null) continue;
            float[] r = uv[f];
            if (r[2] == 0 && r[3] == 0) continue;
            float u1 = r[0], v1 = r[1], u2 = r[0] + r[2], v2 = r[1] + r[3];
            float[][] vs = faces[f];
            float[][] tex = {{u2, v1}, {u1, v1}, {u1, v2}, {u2, v2}};
            float[] q = new float[QUAD_FLOATS];
            for (int k = 0; k < 4; k++) {
                float[] p = vs[k].clone();
                if (rotated) rotate(p, pv, rx, ry, rz);
                q[k * 5] = p[0]; q[k * 5 + 1] = p[1]; q[k * 5 + 2] = p[2];
                q[k * 5 + 3] = tex[k][0] / tw; q[k * 5 + 4] = tex[k][1] / th;
            }
            // normal from (v1 - v0) x (v2 - v1) ... use diagonal cross for robustness
            float ax = q[10] - q[0], ay = q[11] - q[1], az = q[12] - q[2];
            float bx = q[15] - q[5], by = q[16] - q[6], bz = q[17] - q[7];
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f) { // flat cube (size 0 on one axis): use face axis
                float[] fn = {-1, 0, 0, 1, 0, 0, 0, 0, -1, 0, 0, 1, 0, 1, 0, 0, -1, 0};
                nx = fn[f * 3]; ny = fn[f * 3 + 1]; nz = fn[f * 3 + 2]; len = 1;
            }
            // vertex order is CCW seen from outside, so this cross product points outward
            q[20] = nx / len; q[21] = ny / len; q[22] = nz / len;
            out.add(q);
        }
    }

    private static float[] vec2(JsonObject o, String key) {
        float[] v = {0, 0};
        if (o.has(key)) { JsonArray a = o.getAsJsonArray(key); v[0] = a.get(0).getAsFloat(); if (a.size() > 1) v[1] = a.get(1).getAsFloat(); }
        return v;
    }

    /** p -= pivot; rotate X, then Y, then Z (= matrix Rz*Ry*Rx); p += pivot */
    static void rotate(float[] p, float[] pv, double rx, double ry, double rz) {
        double x = p[0] - pv[0], y = p[1] - pv[1], z = p[2] - pv[2];
        double c = Math.cos(rx), s = Math.sin(rx);
        double y2 = y * c - z * s, z2 = y * s + z * c; y = y2; z = z2;
        c = Math.cos(ry); s = Math.sin(ry);
        double x2 = x * c + z * s; z2 = -x * s + z * c; x = x2; z = z2;
        c = Math.cos(rz); s = Math.sin(rz);
        x2 = x * c - y * s; y2 = x * s + y * c; x = x2; y = y2;
        p[0] = (float) (x + pv[0]); p[1] = (float) (y + pv[1]); p[2] = (float) (z + pv[2]);
    }
}

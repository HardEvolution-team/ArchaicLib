package com.electrifiedded.archaiclib.client.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 1.7.10 Forge {@code AdvancedModelLoader.loadModel(rl)} / {@code IModelCustom} (WavefrontObject) for 1.12:
 * immediate-mode OBJ with {@link #renderAll()}, {@link #renderPart(String)}, {@link #renderOnly(String...)},
 * {@link #renderAllExcept(String...)}. Groups come from {@code g}/{@code o} lines; polygons are fan-triangulated;
 * V is flipped like 1.7 ({@code 1 - v}). Missing normals are computed per face. Loaded lazily on first render,
 * so it can be built in a renderer constructor before resource packs (archaic originals) are available.
 */
@SideOnly(Side.CLIENT)
public class LegacyObjModel {
    private final ResourceLocation location;
    private Map<String, float[]> groups; // per group: triangles x,y,z,u,v,nx,ny,nz
    private boolean failed;

    public LegacyObjModel(ResourceLocation location) {
        this.location = location;
    }

    public static LegacyObjModel load(ResourceLocation location) {
        return new LegacyObjModel(location);
    }

    public boolean isLoaded() {
        ensure();
        return groups != null && !groups.isEmpty();
    }

    public java.util.Set<String> groupNames() {
        ensure();
        return groups == null ? java.util.Collections.emptySet() : groups.keySet();
    }

    public void renderAll() {
        ensure();
        if (groups != null) for (float[] g : groups.values()) draw(g);
    }

    public void renderPart(String name) {
        ensure();
        if (groups == null) return;
        float[] g = groups.get(name.toLowerCase(Locale.ROOT));
        if (g != null) draw(g);
    }

    public void renderOnly(String... names) {
        for (String n : names) renderPart(n);
    }

    public void renderAllExcept(String... names) {
        ensure();
        if (groups == null) return;
        outer:
        for (Map.Entry<String, float[]> e : groups.entrySet()) {
            for (String n : names) if (n.equalsIgnoreCase(e.getKey())) continue outer;
            draw(e.getValue());
        }
    }

    private static void draw(float[] d) {
        if (d.length == 0) return;
        Tessellator t = Tessellator.getInstance();
        BufferBuilder b = t.getBuffer();
        b.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_TEX_NORMAL);
        for (int i = 0; i < d.length; i += 8)
            b.pos(d[i], d[i + 1], d[i + 2]).tex(d[i + 3], d[i + 4]).normal(d[i + 5], d[i + 6], d[i + 7]).endVertex();
        t.draw();
    }

    private void ensure() {
        if (groups != null || failed) return;
        try (InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(location).getInputStream()) {
            groups = parse(in);
        } catch (Exception e) {
            failed = true;
            org.apache.logging.log4j.LogManager.getLogger("ArchaicLib").warn("[ArchaicLib] OBJ model {} failed to load: {}", location, e.toString());
        }
    }

    /** Parses OBJ text (also usable server-side/tests). */
    public static Map<String, float[]> parse(InputStream in) throws java.io.IOException {
        List<float[]> v = new ArrayList<>(), vt = new ArrayList<>(), vn = new ArrayList<>();
        Map<String, List<Float>> out = new LinkedHashMap<>();
        List<Float> cur = out.computeIfAbsent("default", k -> new ArrayList<>());
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = r.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");
            switch (p[0]) {
                case "v" -> v.add(new float[]{f(p, 1), f(p, 2), f(p, 3)});
                case "vt" -> vt.add(new float[]{f(p, 1), 1.0F - (p.length > 2 ? f(p, 2) : 0)});
                case "vn" -> vn.add(new float[]{f(p, 1), f(p, 2), f(p, 3)});
                case "g", "o" -> cur = out.computeIfAbsent(p.length > 1 ? p[1].toLowerCase(Locale.ROOT) : "default", k -> new ArrayList<>());
                case "f" -> {
                    int n = p.length - 1;
                    if (n < 3) break;
                    int[][] idx = new int[n][3];
                    for (int i = 0; i < n; i++) {
                        String[] s = p[i + 1].split("/");
                        idx[i][0] = ref(s, 0, v.size());
                        idx[i][1] = ref(s, 1, vt.size());
                        idx[i][2] = ref(s, 2, vn.size());
                    }
                    float[] fn = faceNormal(v.get(idx[0][0]), v.get(idx[1][0]), v.get(idx[2][0]));
                    for (int i = 1; i + 1 < n; i++)
                        for (int k : new int[]{0, i, i + 1}) {
                            float[] pos = v.get(idx[k][0]);
                            float[] uv = idx[k][1] >= 0 ? vt.get(idx[k][1]) : new float[]{0, 0};
                            float[] nn = idx[k][2] >= 0 ? vn.get(idx[k][2]) : fn;
                            for (float x : pos) cur.add(x);
                            cur.add(uv[0]);
                            cur.add(uv[1]);
                            for (float x : nn) cur.add(x);
                        }
                }
                default -> { }
            }
        }
        Map<String, float[]> res = new LinkedHashMap<>();
        for (Map.Entry<String, List<Float>> e : out.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            float[] a = new float[e.getValue().size()];
            for (int i = 0; i < a.length; i++) a[i] = e.getValue().get(i);
            res.put(e.getKey(), a);
        }
        return res;
    }

    private static float f(String[] p, int i) {
        return Float.parseFloat(p[i]);
    }

    private static int ref(String[] s, int i, int size) {
        if (s.length <= i || s[i].isEmpty()) return -1;
        int n = Integer.parseInt(s[i]);
        return n < 0 ? size + n : n - 1;
    }

    private static float[] faceNormal(float[] a, float[] b, float[] c) {
        float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        float wx = c[0] - a[0], wy = c[1] - a[1], wz = c[2] - a[2];
        float x = uy * wz - uz * wy, y = uz * wx - ux * wz, z = ux * wy - uy * wx;
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return l == 0 ? new float[]{0, 1, 0} : new float[]{x / l, y / l, z / l};
    }
}

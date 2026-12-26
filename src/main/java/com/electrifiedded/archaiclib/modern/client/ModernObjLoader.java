package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.block.ModernAssetFixer;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.*;
import net.minecraftforge.common.model.IModelState;
import net.minecraftforge.common.model.TRSRTransformation;

import javax.vecmath.Matrix4f;
import javax.vecmath.Point3f;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;

/**
 * 1.14+ model json with {@code "loader": "neoforge:obj"} (forge:obj): the mesh of an OBJ file, textures through the
 * "#name" entries of the json, "display" and textures inherited along the parents as usual. Works for the domains of
 * {@link ModernAssetFixer}, in block states, item models and part models alike.
 */
public final class ModernObjLoader implements ICustomModelLoader {
    private static boolean on;

    /** client, preInit */
    public static synchronized void install() { if (!on) { on = true; ModelLoaderRegistry.registerLoader(new ModernObjLoader()); } }

    private static IResourceManager resources() { return Minecraft.getMinecraft().getResourceManager(); }

    private static String text(ResourceLocation l) throws IOException {
        try (IResource r = resources().getResource(l)) { return new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8); }
    }

    private static ResourceLocation json(ResourceLocation model) { return new ResourceLocation(model.getNamespace(), model.getPath() + ".json"); }
    private static ResourceLocation parentOf(JsonObject o) {
        if (!o.has("parent")) return null;
        ResourceLocation p = new ResourceLocation(o.get("parent").getAsString());
        return p.getPath().startsWith("builtin/") ? null : new ResourceLocation(p.getNamespace(), "models/" + p.getPath());
    }

    /** the nearest json of the chain that names an OBJ file; null = an ordinary model */
    private static JsonObject geometry(ResourceLocation l) {
        for (int i = 0; l != null && i < 16 && ModernAssetFixer.handles(l.getNamespace()); i++) {
            JsonObject o;
            try { o = new JsonParser().parse(text(json(l))).getAsJsonObject(); } catch (IOException | RuntimeException e) { return null; }
            if (o.has("loader")) return o.get("loader").getAsString().endsWith(":obj") && o.has("model") ? o : null;
            if (o.has("elements")) return null;
            l = parentOf(o);
        }
        return null;
    }

    @Override public boolean accepts(ResourceLocation l) { return !(l instanceof ModelResourceLocation) && l.getPath().startsWith("models/") && geometry(l) != null; }
    @Override public void onResourceManagerReload(IResourceManager m) {}

    @Override
    public IModel loadModel(ResourceLocation l) throws Exception {
        JsonObject g = geometry(l);
        return new Obj(block(l, 0), Mesh.read(new ResourceLocation(g.get("model").getAsString()), g.has("flip_v") && g.get("flip_v").getAsBoolean()));
    }

    private static ModelBlock block(ResourceLocation l, int depth) throws IOException {
        String s = text(json(l));
        ModelBlock b = ModelBlock.deserialize(s);
        b.name = l.toString();
        ResourceLocation p = parentOf(new JsonParser().parse(s).getAsJsonObject());
        if (p != null && depth < 16) b.parent = block(p, depth + 1);
        return b;
    }

    /** triangles and quads by texture name */
    private static final class Mesh {
        /** x y z u v for each of four corners; a triangle repeats the last one */
        private record Face(String texture, float[] v) {}
        final List<Face> faces = new ArrayList<>();

        static Mesh read(ResourceLocation file, boolean flip) throws IOException {
            Mesh m = new Mesh();
            Map<String, String> materials = new HashMap<>();
            List<float[]> pos = new ArrayList<>(), tex = new ArrayList<>();
            // faces before the first "usemtl" are helpers of the model's author, no loader draws them
            String texture = null;
            for (String line : text(file).split("\\R")) {
                String[] w = line.trim().split("\\s+");
                switch (w[0]) {
                    case "mtllib": materials(new ResourceLocation(file.getNamespace(), file.getPath().substring(0, file.getPath().lastIndexOf('/') + 1) + w[1]), materials); break;
                    case "usemtl": texture = materials.getOrDefault(w[1], "#particle"); break;
                    case "v": pos.add(new float[]{Float.parseFloat(w[1]), Float.parseFloat(w[2]), Float.parseFloat(w[3])}); break;
                    case "vt": { float v = Float.parseFloat(w[2]); tex.add(new float[]{Float.parseFloat(w[1]), flip ? 1 - v : v}); break; }
                    case "f": {
                        if (texture == null) break;
                        float[][] c = new float[w.length - 1][];
                        for (int i = 0; i < c.length; i++) {
                            String[] id = w[i + 1].split("/");
                            float[] p = at(pos, id[0]), t = id.length > 1 && !id[1].isEmpty() ? at(tex, id[1]) : new float[2];
                            c[i] = new float[]{p[0], p[1], p[2], t[0], t[1]};
                        }
                        // a polygon as a fan of quads
                        for (int i = 1; i < c.length - 1; i += 2) m.faces.add(new Face(texture, join(c[0], c[i], c[i + 1], c[Math.min(i + 2, c.length - 1)])));
                        break;
                    }
                    default:
                }
            }
            return m;
        }

        private static float[] at(List<float[]> l, String i) { int n = Integer.parseInt(i); return l.get(n < 0 ? l.size() + n : n - 1); }
        private static float[] join(float[]... c) { float[] r = new float[20]; for (int i = 0; i < 4; i++) System.arraycopy(c[i], 0, r, i * 5, 5); return r; }

        private static void materials(ResourceLocation file, Map<String, String> out) throws IOException {
            String name = null;
            for (String line : text(file).split("\\R")) {
                String[] w = line.trim().split("\\s+");
                if (w[0].equals("newmtl")) name = w[1];
                else if (w[0].equals("map_Kd") && name != null) out.put(name, w[w.length - 1]);
            }
        }
    }

    private record Obj(ModelBlock block, Mesh mesh) implements IModel {
        /** unlike ModelBlock.resolveTextureName this follows references within one inherited file, as 1.13+ does */
        private ResourceLocation texture(String t) {
            for (int i = 0; i < 16 && t.startsWith("#"); i++) {
                String to = null;
                for (ModelBlock b = block; b != null && to == null; b = b.parent) to = b.textures.get(t.substring(1));
                t = to == null ? "missingno" : to;
            }
            return new ResourceLocation(t);
        }

        @Override
        public Collection<ResourceLocation> getTextures() {
            ImmutableSet.Builder<ResourceLocation> s = ImmutableSet.builder();
            s.add(texture("#particle"));
            for (Mesh.Face f : mesh.faces) s.add(texture(f.texture));
            return s.build();
        }

        @Override
        public IModel retexture(ImmutableMap<String, String> t) {
            ModelBlock b = new ModelBlock(null, new ArrayList<>(), new HashMap<>(t), block.isAmbientOcclusion(), true, ItemCameraTransforms.DEFAULT, new ArrayList<>());
            b.parent = block;
            return new Obj(b, mesh);
        }

        @Override
        public IBakedModel bake(IModelState state, VertexFormat format, Function<ResourceLocation, TextureAtlasSprite> sprites) {
            Map<TransformType, TRSRTransformation> views = new EnumMap<>(TransformType.class);
            views.putAll(PerspectiveMapWrapper.getTransforms(block.getAllTransforms()));
            views.putAll(PerspectiveMapWrapper.getTransforms(state));
            Matrix4f m = state.apply(Optional.empty()).orElse(TRSRTransformation.identity()).getMatrix();
            Map<String, TextureAtlasSprite> bySprite = new HashMap<>();
            List<BakedQuad> quads = new ArrayList<>(mesh.faces.size());
            for (Mesh.Face f : mesh.faces) {
                BakedQuad q = quad(f.v, m, bySprite.computeIfAbsent(f.texture, t -> sprites.apply(texture(t))));
                if (q != null) quads.add(q);
            }
            Map<EnumFacing, List<BakedQuad>> none = new EnumMap<>(EnumFacing.class);
            for (EnumFacing f : EnumFacing.VALUES) none.put(f, Collections.emptyList());
            // no ambient occlusion: it is computed for faces that lie along the block
            IBakedModel b = new SimpleBakedModel(quads, none, false, true, sprites.apply(texture("#particle")), ItemCameraTransforms.DEFAULT, ItemOverrideList.NONE);
            return new PerspectiveMapWrapper(b, ImmutableMap.copyOf(views));
        }

        private static BakedQuad quad(float[] v, Matrix4f m, TextureAtlasSprite s) {
            Point3f[] p = new Point3f[4];
            for (int i = 0; i < 4; i++) m.transform(p[i] = new Point3f(v[i * 5], v[i * 5 + 1], v[i * 5 + 2]));
            float ax = p[2].x - p[0].x, ay = p[2].y - p[0].y, az = p[2].z - p[0].z, bx = p[3].x - p[1].x, by = p[3].y - p[1].y, bz = p[3].z - p[1].z;
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-9f) return null;
            int normal = (byte) (nx / len * 127) & 255 | ((byte) (ny / len * 127) & 255) << 8 | ((byte) (nz / len * 127) & 255) << 16;
            int[] d = new int[28];
            for (int i = 0; i < 4; i++) {
                int o = i * 7;
                d[o] = Float.floatToRawIntBits(p[i].x);
                d[o + 1] = Float.floatToRawIntBits(p[i].y);
                d[o + 2] = Float.floatToRawIntBits(p[i].z);
                d[o + 3] = -1;
                d[o + 4] = Float.floatToRawIntBits(s.getInterpolatedU(v[i * 5 + 3] * 16));
                d[o + 5] = Float.floatToRawIntBits(s.getInterpolatedV(v[i * 5 + 4] * 16));
                d[o + 6] = normal;
            }
            return new BakedQuad(d, -1, EnumFacing.getFacingFromVector(nx, ny, nz), s, true, DefaultVertexFormats.ITEM);
        }
    }
}

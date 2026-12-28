package com.electrifiedded.archaiclib.haev.client.shader;

import com.electrifiedded.archaiclib.client.texture.Dxt5;
import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.client.config.GothicPack;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.property.IExtendedBlockState;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.opengl.GL11.*;

/**
 * Pictures of the Gothic pack with their relief, for {@code horror/relief.glsl}: two texture arrays, colour + height
 * (DXT5) and normal + roughness + metal, half as large. They are made beside the game, go to the graphics card a few a
 * frame and are used once all are there. A third texture tells what every side of a block shows: it is read from the
 * block's model, so blocks of any mod work.
 */
final class ReliefTextures {
    private static final int HALF = GothicPack.SIZE / 2, A_FRAME = 3, FACE = 4, ROW = 6 * FACE, ROWS = 4096, S3TC_SRGB_DXT5 = 0x8C4F;

    /** Rows of the table that are taken, by their content. Number 0 = nothing of ours. */
    private static final Map<List<Float>, Integer> KINDS = new HashMap<>();
    private static final FloatBuffer TABLE = BufferUtils.createFloatBuffer(ROWS * ROW * 4);
    /** Numbers of blocks with a tile entity, by everything their model is chosen from. */
    private static final Map<Object, Short> PLACED = new HashMap<>();
    private static final Map<String, Integer> LAYERS = new HashMap<>();
    private static boolean known, changed;

    private record Layer(int number, ByteBuffer paint, ByteBuffer relief) {}

    private List<CompletableFuture<Layer>> loading;
    private boolean ready, failed;
    private int paints, reliefs, table;

    /** Forgets what the blocks look like, after the resources have changed. */
    static void reset() {
        KINDS.clear();
        PLACED.clear();
        LAYERS.clear();
        known = false;
    }

    private static void layers() {
        if (known) return;
        known = changed = true;
        for (int i = 0; i < TABLE.capacity(); i++) TABLE.put(i, 0);
        for (GothicPack.Picture p : GothicPack.reliefs()) LAYERS.put(p.name(), LAYERS.size());
    }

    /** The same for a block in the world whose tile entity knows how it looks: machines have their sides and their fire there. */
    static short placed(IBlockState state, World world, BlockPos at) {
        if (!GothicPack.active()) return 0;
        try {
            state = state.getBlock().getExtendedState(state.getActualState(world, at), world, at);
            Object key = state;
            if (state instanceof IExtendedBlockState e) {
                List<Object> all = new ArrayList<>();
                all.add(e.getClean());
                all.add(new HashMap<>(e.getUnlistedProperties()));
                key = all;
            }
            Short known = PLACED.get(key);
            if (known == null) {
                if (PLACED.size() > 16384) PLACED.clear();              // a mod with something new in every state
                PLACED.put(key, known = code(state));
            }
            return known;
        } catch (Throwable t) {                                         // a block that cannot stand being asked: no relief
            return 0;
        }
    }

    /** Number of the row in the table that describes this block, 0 = it shows nothing of ours. */
    static short code(IBlockState state) {
        if (!GothicPack.active()) return 0;
        layers();
        IBakedModel model = Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(state);
        float[] row = new float[ROW * 4];
        boolean any = false;
        List<BakedQuad> loose = model.getQuads(state, null, 0);
        for (EnumFacing side : EnumFacing.VALUES) {
            float best = 0, within = 0;
            float[] face = null;
            boolean covered = false;
            for (List<BakedQuad> quads : Arrays.asList(model.getQuads(state, side, 0), loose)) for (BakedQuad q : quads) {
                if (q.getFace() != side) continue;
                GothicPack.Texture t = q.getSprite() == null ? null : GothicPack.texture(q.getSprite().getIconName());
                // Something else on the same plane, a lamp or a sign: the relief would hide it.
                if (t == null) covered |= quads != loose && whole(q);
                float[] f = face(q, side);
                if (f != null && f[3] > .01f) within = f[3];
                if (f != null && f[16] > best + .001f) {
                    best = f[16];
                    face = f;
                }
            }
            if (face == null || covered) continue;
            if (within > 0 && face[3] < .01f) {                         // stairs: one plane at the border, one inside
                face[2] += 2;
                face[3] = within;
            }
            System.arraycopy(face, 0, row, side.getIndex() * FACE * 4, FACE * 4);
            any = true;
        }
        if (!any) return 0;
        List<Float> key = new ArrayList<>(row.length);
        for (float v : row) key.add(v);
        Integer code = KINDS.get(key);
        if (code == null) {
            if (KINDS.size() >= ROWS - 1) return 0;
            KINDS.put(key, code = KINDS.size() + 1);
            for (int i = 0; i < row.length; i++) TABLE.put(code * ROW * 4 + i, row[i]);
            changed = true;
        }
        return code.shortValue();
    }

    private static boolean whole(BakedQuad q) {
        int[] v = q.getVertexData();
        float wide = 0;
        for (int i = 0; i < 3; i++) {
            float a = Float.intBitsToFloat(v[i]), b = Float.intBitsToFloat(v[v.length / 2 + i]);
            wide = Math.max(wide, Math.abs(a - b));
        }
        return wide > .4f;
    }

    /**
     * Four texels of the table: layer + 1, depth, flags (1 endless, 2 not at the border of the block, 4 colour of the biome),
     * place of the plane inside the block; how the picture lies on the face; both colours. Then the area. Null if the quad
     * shows no picture of ours or stretches it.
     */
    private static float[] face(BakedQuad quad, EnumFacing side) {
        if (quad.getSprite() == null) return null;
        GothicPack.Texture t = GothicPack.texture(quad.getSprite().getIconName());
        Integer layer = t == null || t.mode() == 2 ? null : LAYERS.get(t.picture().name());
        if (layer == null) return null;
        int[] v = quad.getVertexData();
        int stride = v.length / 4, uv = quad.getFormat().getUvOffsetById(0) / 4;
        int nx = side.getXOffset(), ny = side.getYOffset(), nz = side.getZOffset();
        float[] s = new float[4], d = new float[4], a = new float[4], b = new float[4];
        float plane = 0;
        for (int i = 0; i < 4; i++) {
            float x = Float.intBitsToFloat(v[i * stride]), y = Float.intBitsToFloat(v[i * stride + 1]), z = Float.intBitsToFloat(v[i * stride + 2]);
            float at = x * Math.abs(nx) + y * Math.abs(ny) + z * Math.abs(nz);
            if (i > 0 && Math.abs(at - plane) > .001f) return null;     // slanted
            plane = at;
            // The same axes as in relief.glsl: across and down.
            s[i] = ny != 0 ? x : nz * x - nx * z;
            d[i] = ny != 0 ? ny * z : -y;
            a[i] = quad.getSprite().getUnInterpolatedU(Float.intBitsToFloat(v[i * stride + uv])) / 16;
            b[i] = quad.getSprite().getUnInterpolatedV(Float.intBitsToFloat(v[i * stride + uv + 1])) / 16;
        }
        float s1 = s[1] - s[0], d1 = d[1] - d[0], s2 = s[3] - s[0], d2 = d[3] - d[0], det = s1 * d2 - s2 * d1;
        if (Math.abs(det) < 1e-4f) return null;
        float[] m = {((a[1] - a[0]) * d2 - (a[3] - a[0]) * d1) / det, ((a[3] - a[0]) * s1 - (a[1] - a[0]) * s2) / det,
                ((b[1] - b[0]) * d2 - (b[3] - b[0]) * d1) / det, ((b[3] - b[0]) * s1 - (b[1] - b[0]) * s2) / det};
        for (int i = 0; i < 4; i++) {
            float whole = Math.round(m[i]);
            if (Math.abs(m[i] - whole) > .08f) return null;
            m[i] = whole;
        }
        if (Math.abs(m[0] * m[3] - m[1] * m[2]) != 1) return null;
        float du = a[0] - m[0] * s[0] - m[1] * d[0], dv = b[0] - m[2] * s[0] - m[3] * d[0];
        if (Math.abs(du - Math.round(du)) > .03f || Math.abs(dv - Math.round(dv)) > .03f) return null;   // moved
        float off = Math.abs(plane - Math.round(plane));
        if (Math.abs(off * 16 - Math.round(off * 16)) > .05f) return null;
        boolean inside = off > .01f;
        float[] out = new float[17];
        out[0] = layer + 1;
        out[1] = t.picture().depth();
        out[2] = (t.picture().endless() ? 1 : 0) + (inside ? 2 : 0) + (t.biome() ? 4 : 0);
        out[3] = off;
        System.arraycopy(m, 0, out, 4, 4);
        for (int i = 0; i < 3; i++) {
            out[8 + i] = (float) Math.pow(t.plain()[i], 2.2);
            out[12 + i] = (float) Math.pow(t.biome() ? 1.45f : t.tinted()[i], 2.2);
        }
        out[16] = Math.abs(det);
        return out;
    }

    /** Binds the textures; false while there is nothing to show. The caller has unbound the unpack buffer. */
    boolean bind(int paintUnit, int reliefUnit, int tableUnit) {
        if (!GothicPack.active() || failed) return false;
        layers();
        if (LAYERS.isEmpty()) return false;
        if (loading == null && !ready) {
            loading = new ArrayList<>();
            LAYERS.forEach((name, number) -> loading.add(CompletableFuture.supplyAsync(() -> decode(name, number), GothicPack.workers())));
        }
        if (!ready && !load(paintUnit, reliefUnit)) return false;
        GL13.glActiveTexture(tableUnit);
        if (table == 0) {
            table = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, table);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            changed = true;
        } else glBindTexture(GL_TEXTURE_2D, table);
        if (changed) {
            TABLE.clear();
            glTexImage2D(GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, ROW, ROWS, 0, GL_RGBA, GL_FLOAT, TABLE);
            changed = false;
        }
        GL13.glActiveTexture(paintUnit);
        glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, paints);
        GL13.glActiveTexture(reliefUnit);
        glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, reliefs);
        return true;
    }

    /** Takes a few finished layers; true when it was the last of them. */
    private boolean load(int paintUnit, int reliefUnit) {
        int target = GL30.GL_TEXTURE_2D_ARRAY;
        try {
            if (paints == 0) {
                GL13.glActiveTexture(paintUnit);
                paints = array();
                int level = 0;
                for (int s = GothicPack.SIZE; s > 0; s >>= 1, level++)
                    GL13.glCompressedTexImage3D(target, level, S3TC_SRGB_DXT5, s, s, LAYERS.size(), 0, Dxt5.size(s, s) * LAYERS.size(), 0L);
                GL13.glActiveTexture(reliefUnit);
                reliefs = array();
                GL12.glTexImage3D(target, 0, GL_RGBA8, HALF, HALF, LAYERS.size(), 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
            }
            int n = 0;
            for (var it = loading.iterator(); it.hasNext() && n < A_FRAME; ) {
                CompletableFuture<Layer> f = it.next();
                if (!f.isDone()) continue;
                Layer l = f.join();
                it.remove();
                n++;
                GL13.glActiveTexture(paintUnit);
                glBindTexture(target, paints);
                int at = 0, level = 0;
                for (int s = GothicPack.SIZE; s > 0; s >>= 1, level++) {
                    int size = Dxt5.size(s, s);
                    l.paint.limit(at + size).position(at);
                    GL13.glCompressedTexSubImage3D(target, level, 0, 0, l.number, s, s, 1, S3TC_SRGB_DXT5, l.paint);
                    at += size;
                }
                GL13.glActiveTexture(reliefUnit);
                glBindTexture(target, reliefs);
                GL12.glTexSubImage3D(target, 0, 0, 0, l.number, HALF, HALF, 1, GL_RGBA, GL_UNSIGNED_BYTE, l.relief);
            }
            if (!loading.isEmpty()) return false;
            GL13.glActiveTexture(reliefUnit);
            glBindTexture(target, reliefs);
            GL30.glGenerateMipmap(target);
            loading = null;
            return ready = true;
        } catch (RuntimeException e) {
            HaevModule.LOGGER.error("[Shaders] relief of the Gothic pack cannot be read", e);
            failed = true;
            return false;
        }
    }

    private static Layer decode(String name, int number) {
        try {
            int[] c = GothicPack.resize(GothicPack.pixels(name, 'c'), GothicPack.SIZE), n = GothicPack.pixels(name, 'n'), m = GothicPack.pixels(name, 'm');
            int[] high = GothicPack.resize(m, GothicPack.SIZE);
            for (int i = 0; i < c.length; i++) c[i] = c[i] & 0xFFFFFF | (high[i] >> 16 & 255) << 24;
            ByteBuffer paint = BufferUtils.createByteBuffer(Dxt5.sizeWithMips(GothicPack.SIZE)), relief = BufferUtils.createByteBuffer(HALF * HALF * 4);
            Dxt5.encodeWithMips(c, GothicPack.SIZE, paint);
            boolean window = GothicPack.window(name);                   // how dense it is instead of metal
            for (int i = 0; i < n.length; i++) relief.put((byte) (n[i] >> 16)).put((byte) (n[i] >> 8)).put((byte) n[i]).put((byte) (window ? m[i] : m[i] >> 8));
            paint.flip();
            relief.flip();
            return new Layer(number, paint, relief);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static int array() {
        int id = glGenTextures(), target = GL30.GL_TEXTURE_2D_ARRAY;
        glBindTexture(target, id);
        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(target, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(target, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexParameterf(target, 0x84FE, 8);                             // anisotropic filtering
        return id;
    }

    void delete() {
        if (paints != 0) glDeleteTextures(paints);
        if (reliefs != 0) glDeleteTextures(reliefs);
        if (table != 0) glDeleteTextures(table);
        paints = reliefs = table = 0;
        if (loading != null) for (CompletableFuture<Layer> f : loading) f.cancel(false);
        loading = null;
        ready = failed = false;
        reset();
    }
}

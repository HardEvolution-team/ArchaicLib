package com.electrifiedded.archaiclib.hyg;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.ByteBuffer;
import java.util.Random;

/**
 * Tiling smooth noise for realistic grass, one fetch instead of a dozen hashes per vertex.
 * r = meadow height, g = patches, b = wind gusts, a = fine clumps. Every channel spans 0..1.
 */
final class GrassNoise {

    private static final int SIZE = 256;
    private static final int LEVELS = 8;
    private static int textureId = -1;

    private GrassNoise() {}

    static int getTextureId() {
        if (textureId == -1) create();
        return textureId;
    }

    private static void create() {
        Random rnd = new Random(0x47524153L);
        float[][] ch = {
                channel(rnd, new int[]{4, 9, 20}, new float[]{0.6f, 0.3f, 0.1f}),
                channel(rnd, new int[]{4, 10, 24}, new float[]{0.5f, 0.3f, 0.2f}),
                channel(rnd, new int[]{4, 9}, new float[]{0.6f, 0.4f}),
                channel(rnd, new int[]{24, 56}, new float[]{0.5f, 0.5f})
        };
        textureId = TextureUtil.glGenTextures();
        GlStateManager.bindTexture(textureId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, LEVELS);
        int n = SIZE;
        for (int level = 0; level <= LEVELS; level++) {
            ByteBuffer buf = BufferUtils.createByteBuffer(n * n * 4);
            for (int i = 0; i < n * n; i++)
                for (float[] c : ch) buf.put((byte) Math.round(c[i] * 255f));
            buf.flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, level, GL11.GL_RGBA8, n, n, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            if (n == 1) break;
            for (int c = 0; c < 4; c++) ch[c] = half(ch[c], n);
            n >>= 1;
        }
        GlStateManager.bindTexture(0);
    }

    private static float[] half(float[] v, int n) {
        int m = n >> 1;
        float[] out = new float[m * m];
        for (int y = 0; y < m; y++)
            for (int x = 0; x < m; x++) {
                int i = y * 2 * n + x * 2;
                out[y * m + x] = (v[i] + v[i + 1] + v[i + n] + v[i + n + 1]) * 0.25f;
            }
        return out;
    }

    /** Sum of periodic value noises, stretched to the full 0..1 range. */
    private static float[] channel(Random rnd, int[] periods, float[] weights) {
        float[] out = new float[SIZE * SIZE];
        for (int o = 0; o < periods.length; o++) {
            int p = periods[o];
            float[] g = new float[p * p];
            for (int i = 0; i < g.length; i++) g[i] = rnd.nextFloat();
            for (int y = 0; y < SIZE; y++) {
                float fy = (y + 0.5f) / SIZE * p;
                int y0 = (int) fy;
                float ty = fy - y0;
                ty = ty * ty * (3f - 2f * ty);
                int a = (y0 % p) * p, b = ((y0 + 1) % p) * p;
                for (int x = 0; x < SIZE; x++) {
                    float fx = (x + 0.5f) / SIZE * p;
                    int x0 = (int) fx;
                    float tx = fx - x0;
                    tx = tx * tx * (3f - 2f * tx);
                    int l = x0 % p, r = (x0 + 1) % p;
                    float top = g[a + l] + (g[a + r] - g[a + l]) * tx;
                    float bot = g[b + l] + (g[b + r] - g[b + l]) * tx;
                    out[y * SIZE + x] += (top + (bot - top) * ty) * weights[o];
                }
            }
        }
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (float v : out) { min = Math.min(min, v); max = Math.max(max, v); }
        for (int i = 0; i < out.length; i++) out[i] = (out[i] - min) / (max - min);
        return out;
    }
}

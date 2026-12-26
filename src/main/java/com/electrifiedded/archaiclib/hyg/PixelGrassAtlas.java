package com.electrifiedded.archaiclib.hyg;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.ByteBuffer;
import java.util.Random;

/**
 * Procedurally drawn pixel-art grass tufts, 1 texel = 1/16 block like vanilla textures.
 * Atlas: 8 tiles of 8x16 texels (tufts occupy the lower 12 rows), sorted short → tall.
 *
 * Mipmaps preserve alpha-test coverage (Castaño), so thin pixel blades don't dissolve and
 * sparkle at a distance — the main reason the old pixel mode flickered.
 */
public final class PixelGrassAtlas {

    public static final int TILES = 8;
    public static final int TILE_W = 8;
    public static final int H = 16;
    public static final int W = TILES * TILE_W;
    private static final int MAX_LEVEL = 3;

    private static int textureId = -1;

    private PixelGrassAtlas() {}

    public static int getTextureId() {
        if (textureId == -1) create();
        return textureId;
    }

    public static void dispose() {
        if (textureId != -1) {
            TextureUtil.deleteTexture(textureId);
            textureId = -1;
        }
    }

    private static void create() {
        float[] lum = new float[W * H];
        float[] alpha = new float[W * H];
        Random rnd = new Random(0x48594721L);

        for (int tile = 0; tile < TILES; tile++) {
            int maxH = 6 + Math.round(tile * 6f / (TILES - 1)); // 6..12 px
            int blades = 3 + (tile >= 3 ? 1 : 0) + (tile >= 6 ? 1 : 0);
            for (int b = 0; b < blades; b++) {
                float baseX = 1.2f + rnd.nextFloat() * 5.6f;
                int h = b == 0 ? maxH : Math.max(3, Math.round(maxH * (0.55f + 0.45f * rnd.nextFloat())));
                // Fan outwards from the tuft centre, 1..3 px of drift over the blade
                float drift = (baseX - TILE_W * 0.5f) / (TILE_W * 0.5f) * (1f + rnd.nextFloat() * 2f)
                        + (rnd.nextFloat() - 0.5f) * 1.2f;
                boolean thick = rnd.nextFloat() < 0.5f;
                float shade = 0.9f + rnd.nextFloat() * 0.15f;
                for (int y = 0; y < h; y++) {
                    float f = (float) y / Math.max(h - 1, 1);
                    int x = Math.round(baseX + drift * f * f);
                    if (x < 0 || x >= TILE_W) break;
                    float l = (0.48f + 0.44f * f + (rnd.nextFloat() - 0.5f) * 0.08f) * shade;
                    if (y == h - 1) l = Math.min(1f, l * 1.12f);
                    put(lum, alpha, tile, x, y, l);
                    if (thick && y < h * 0.4f && x + 1 < TILE_W) put(lum, alpha, tile, x + 1, y, l * 0.9f);
                }
            }
        }

        // Bleed colour into transparent texels so mip averaging doesn't darken edges
        for (int i = 0; i < lum.length; i++) if (alpha[i] == 0f) lum[i] = 0.7f;

        textureId = TextureUtil.glGenTextures();
        GlStateManager.bindTexture(textureId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, MAX_LEVEL);

        float[] coverage = new float[TILES];
        for (int t = 0; t < TILES; t++) coverage[t] = tileCoverage(alpha, W, H, t, TILE_W, 1f);

        int w = W, h = H;
        for (int level = 0; level <= MAX_LEVEL; level++) {
            if (level > 0) {
                int nw = w / 2, nh = h / 2;
                float[] nl = new float[nw * nh], na = new float[nw * nh];
                for (int y = 0; y < nh; y++) {
                    for (int x = 0; x < nw; x++) {
                        float a = 0f, l = 0f, lw = 0f;
                        for (int dy = 0; dy < 2; dy++) {
                            for (int dx = 0; dx < 2; dx++) {
                                int i = (y * 2 + dy) * w + (x * 2 + dx);
                                a += alpha[i];
                                l += lum[i] * (alpha[i] + 0.01f);
                                lw += alpha[i] + 0.01f;
                            }
                        }
                        na[y * nw + x] = a * 0.25f;
                        nl[y * nw + x] = l / lw;
                    }
                }
                w = nw; h = nh; lum = nl; alpha = na;
                int tw = TILE_W >> level;
                for (int t = 0; t < TILES; t++) preserveCoverage(alpha, w, h, t, tw, coverage[t]);
            }
            upload(level, w, h, lum, alpha);
        }
        GlStateManager.bindTexture(0);
    }

    private static void put(float[] lum, float[] alpha, int tile, int x, int y, float l) {
        int i = y * W + tile * TILE_W + x;
        lum[i] = l;
        alpha[i] = 1f;
    }

    private static float tileCoverage(float[] alpha, int w, int h, int tile, int tw, float scale) {
        int n = 0;
        for (int y = 0; y < h; y++)
            for (int x = tile * tw; x < (tile + 1) * tw; x++)
                if (alpha[y * w + x] * scale > 0.5f) n++;
        return (float) n / (tw * h);
    }

    /** Scale a tile's alpha so its alpha-tested coverage matches the full-resolution tile. */
    private static void preserveCoverage(float[] alpha, int w, int h, int tile, int tw, float target) {
        float lo = 0.25f, hi = 8f;
        for (int iter = 0; iter < 12; iter++) {
            float mid = (lo + hi) * 0.5f;
            if (tileCoverage(alpha, w, h, tile, tw, mid) < target) lo = mid; else hi = mid;
        }
        float s = (lo + hi) * 0.5f;
        for (int y = 0; y < h; y++)
            for (int x = tile * tw; x < (tile + 1) * tw; x++)
                alpha[y * w + x] = Math.min(1f, alpha[y * w + x] * s);
    }

    private static void upload(int level, int w, int h, float[] lum, float[] alpha) {
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        for (int i = 0; i < w * h; i++) {
            byte l = (byte) Math.round(Math.min(1f, Math.max(0f, lum[i])) * 255f);
            buf.put(l).put(l).put(l).put((byte) Math.round(Math.min(1f, alpha[i]) * 255f));
        }
        buf.flip();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, level, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
    }
}

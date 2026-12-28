package com.electrifiedded.archaiclib.haev.client.config;

import com.electrifiedded.archaiclib.client.texture.Dxt5;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.SoftReference;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * A texture of the {@link GothicPack} in the block atlas. Its pixels and mipmaps are made on other threads before the
 * atlas is stitched, no file is written or read in between. Once the atlas is on the graphics card only a small copy stays.
 */
public final class GothicSprite extends TextureAtlasSprite {
    /** Side of the picture that stays in memory. */
    public static final int SMALL = 32;

    private final GothicPack.Texture texture;
    private static final int SPOT = 16;

    private final int side;
    private GothicSprite twin;
    private volatile int[][] levels;
    private volatile SoftReference<int[][]> old = new SoftReference<>(null);
    private volatile int[] small;
    volatile CompletableFuture<?> wait;
    boolean used;

    GothicSprite(GothicPack.Texture texture, int side) {
        super(texture.name());
        this.texture = texture;
        this.side = side;
        width = height = side;
    }

    /** Looks like another one: takes only a few pixels in the atlas and points to the place of the other once that is known. */
    GothicSprite(GothicPack.Texture texture, GothicSprite twin) {
        super(texture.name());
        this.texture = texture;
        this.twin = twin;
        side = width = height = SPOT;
    }

    void join() { if (twin != null) copyFrom(twin); }

    int side() { return side; }

    void paint(GothicPack.Lit lit) {
        int[][] out = new int[Integer.numberOfTrailingZeros(side) + 1][];
        out[0] = GothicPack.tint(lit, texture);
        boolean clear = texture.picture().clear() || texture.mode() == 2;
        for (int i = 1, s = side; i < out.length; i++, s >>= 1) {
            out[i] = clear ? halfClear(out[i - 1], s) : Dxt5.half(out[i - 1], s);
            if (s >> 1 == SMALL) small = out[i];
        }
        levels = out;
    }

    /** Clear pixels must not darken their neighbours. */
    private static int[] halfClear(int[] px, int side) {
        int s = side >> 1;
        int[] out = new int[s * s];
        for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) {
            int a = 0, r = 0, g = 0, b = 0, at = y * 2 * side + x * 2;
            for (int i = 0; i < 4; i++) {
                int p = px[at + (i & 1) + (i >> 1) * side], w = (p >>> 24) + 1;
                a += w;
                r += (p >> 16 & 255) * w;
                g += (p >> 8 & 255) * w;
                b += (p & 255) * w;
            }
            out[y * s + x] = Math.min(255, a / 4) - (a <= 4 ? 1 : 0) << 24 | r / a << 16 | g / a << 8 | b / a;
        }
        return out;
    }

    private int[][] levels() {
        if (twin != null) {
            int[][] all = twin.levels();
            return java.util.Arrays.copyOfRange(all, Math.max(0, all.length - 1 - Integer.numberOfTrailingZeros(SPOT)), all.length);
        }
        int[][] l = levels;
        if (l == null) l = old.get();
        if (l == null) {
            if (wait != null && !wait.isDone()) try { wait.join(); } catch (RuntimeException ignored) {}   // painted below then
            l = levels;
            if (l == null) {
                try {
                    paint(GothicPack.light(texture.picture(), side));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                l = levels;
                if (wait == null) release();                            // asked after the atlas was done
            }
        }
        return l;
    }

    void release() {
        wait = null;
        if (levels != null) old = new SoftReference<>(levels);
        levels = null;
    }

    /** {@link #SMALL} pixels wide and high. */
    public int[] small() {
        if (twin != null) return twin.small();
        if (small == null) levels();
        return small;
    }

    @Override
    public boolean hasCustomLoader(IResourceManager manager, ResourceLocation location) { return true; }

    /** False: put it into the atlas. */
    @Override
    public boolean load(IResourceManager manager, ResourceLocation location, Function<ResourceLocation, TextureAtlasSprite> textures) {
        levels();
        return false;
    }

    @Override
    public void generateMipmaps(int level) {}

    @Override
    public int getFrameCount() { return 1; }

    @Override
    public int[][] getFrameTextureData(int index) {
        int[][] all = levels();
        int count = Math.min(all.length, net.minecraft.client.Minecraft.getMinecraft().gameSettings.mipmapLevels + 1);
        return count == all.length ? all : java.util.Arrays.copyOf(all, count);
    }

    @Override
    public void clearFramesTextureData() {}
}

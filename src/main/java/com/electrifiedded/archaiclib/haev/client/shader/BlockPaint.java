package com.electrifiedded.archaiclib.haev.client.shader;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockPane;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What a block means for light: its kind and its colour. Lamps shine in the colour of the bright part of their
 * texture, glass passes the colour of its texture, so blocks of any mod work without a list. Vanilla lamps whose
 * texture misleads have fixed colours. Colours are linear.
 */
final class BlockPaint {
    static final int LAMP = 20, WATER = 40, LEAVES = 80, PARTIAL = 120, GLASS = 153, PANE = 178, METAL = 235, POLISHED = 245, SOLID = 255;

    /** r, g, b: colour of the surface, of the light behind glass, or of the lamp (largest channel 1). */
    static final class Paint {
        int kind, level;
        short stuff;                // ReliefTextures.code
        boolean asks;               // its tile entity knows better: ReliefTextures.placed
        float r, g, b, size = .35f;
    }

    private static final Map<Block, float[]> FIXED = new IdentityHashMap<>();
    static {
        float[] fire = {1, .47f, .15f};
        for (Block b : new Block[]{Blocks.TORCH, Blocks.FIRE, Blocks.LIT_FURNACE, Blocks.LIT_PUMPKIN}) FIXED.put(b, fire);
        float[] lava = {1, .30f, .055f};
        for (Block b : new Block[]{Blocks.LAVA, Blocks.FLOWING_LAVA, Blocks.MAGMA}) FIXED.put(b, lava);
        float[] red = {1, .060f, .030f};
        for (Block b : new Block[]{Blocks.REDSTONE_TORCH, Blocks.LIT_REDSTONE_ORE, Blocks.POWERED_REPEATER, Blocks.POWERED_COMPARATOR}) FIXED.put(b, red);
        FIXED.put(Blocks.LIT_REDSTONE_LAMP, new float[]{1, .55f, .24f});
        FIXED.put(Blocks.GLOWSTONE, new float[]{1, .62f, .26f});
        FIXED.put(Blocks.SEA_LANTERN, new float[]{.52f, .88f, 1});
        FIXED.put(Blocks.BEACON, new float[]{.48f, .92f, 1});
        FIXED.put(Blocks.END_ROD, new float[]{1, .86f, .92f});
        FIXED.put(Blocks.PORTAL, new float[]{.42f, .07f, 1});
        FIXED.put(Blocks.END_PORTAL, new float[]{.12f, .55f, .50f});
        FIXED.put(Blocks.END_GATEWAY, new float[]{.40f, .20f, 1});
        FIXED.put(Blocks.END_PORTAL_FRAME, new float[]{.22f, 1, .60f});
        FIXED.put(Blocks.ENDER_CHEST, new float[]{.15f, 1, .62f});
        FIXED.put(Blocks.DRAGON_EGG, new float[]{.50f, .10f, 1});
        FIXED.put(Blocks.BREWING_STAND, new float[]{1, .70f, .25f});
    }

    private final Map<IBlockState, Paint> paints = new IdentityHashMap<>();
    private final Map<String, int[]> pixels = new HashMap<>();

    void clear() {
        paints.clear();
        pixels.clear();
    }

    Paint of(IBlockState state) {
        Paint p = paints.get(state);
        if (p == null) paints.put(state, p = make(state));
        return p;
    }

    private Paint make(IBlockState state) {
        Paint p = new Paint();
        try {
            Material m = state.getMaterial();
            if (m == Material.AIR) return p;
            Block block = state.getBlock();
            p.level = Math.max(0, Math.min(15, state.getLightValue()));
            p.kind = kind(state, block, m);
            p.asks = block.hasTileEntity(state);
            if (!p.asks) p.stuff = ReliefTextures.code(state);
            float[] c = p.level > 0 ? lampColor(state) : p.kind == GLASS || p.kind == PANE ? glassColor(state) : p.kind == 0 ? null : surfaceColor(state);
            if (c != null) {
                p.r = c[0];
                p.g = c[1];
                p.b = c[2];
            }
            if (p.level > 0) {
                if (p.kind == 0 || p.kind == WATER) p.kind = LAMP;
                if (p.kind != LAMP || m == Material.LAVA) p.size = .9f;
            }
        } catch (Throwable t) { // a block of another mod that cannot stand being asked: it is just air for light
            p.kind = p.level = p.stuff = 0;
            p.asks = false;
        }
        return p;
    }

    private static int kind(IBlockState state, Block block, Material m) {
        if (m == Material.WATER) return WATER;
        if (m == Material.LEAVES || block instanceof BlockLeaves) return LEAVES;
        if (state.isOpaqueCube()) {
            if (m == Material.IRON) return METAL;
            if (m == Material.ICE || m == Material.PACKED_ICE) return POLISHED;
            String name = (Block.REGISTRY.getNameForObject(block) + " " + state.getProperties().values()).toLowerCase(Locale.ROOT);
            for (String s : new String[]{"polish", "smooth_", "quartz", "marble", "obsidian", "glazed", "tile", "purpur"})
                if (name.contains(s) && !name.contains("ore")) return POLISHED;
            return SOLID;
        }
        if (m == Material.GLASS || m == Material.ICE || block.getRenderLayer() == BlockRenderLayer.TRANSLUCENT && !m.isLiquid() && m != Material.PORTAL) {
            if (block instanceof BlockPane) return PANE;
            return whole(state) ? GLASS : m == Material.GLASS ? PANE : 0;
        }
        return block instanceof BlockSlab || block instanceof BlockStairs ? PARTIAL : 0;
    }

    /** Vanilla glass says it is no full cube, so its bounds are asked. */
    private static boolean whole(IBlockState state) {
        try {
            return state.getBoundingBox(Minecraft.getMinecraft().world, net.minecraft.util.math.BlockPos.ORIGIN).equals(Block.FULL_BLOCK_AABB);
        } catch (RuntimeException e) {
            return state.isFullCube();
        }
    }

    /** Colour of the light a block gives, for lamps in the world and in the hand. */
    float[] lampColor(IBlockState state) {
        float[] fixed = FIXED.get(state.getBlock());
        if (fixed != null) return fixed;
        int[] px = pixels(state);
        float[] sum = new float[4];
        // The brightest and most colourful pixels are the flame, the rest is the holder.
        if (px != null) for (int c : px) {
            if ((c >>> 24) < 40) continue;
            float r = linear(c >> 16 & 255), g = linear(c >> 8 & 255), b = linear(c & 255), top = Math.max(r, Math.max(g, b));
            float w = top * top * (.25f + (top - Math.min(r, Math.min(g, b))) / (top + .01f));
            sum[0] += r * w;
            sum[1] += g * w;
            sum[2] += b * w;
            sum[3] += w;
        }
        if (sum[3] < 1.0e-4f) {
            float[] map = mapColor(state);
            System.arraycopy(map, 0, sum, 0, 3);
        }
        float top = Math.max(sum[0], Math.max(sum[1], sum[2]));
        if (top < 1.0e-5f) return new float[]{1, .62f, .30f};
        // Light looks paler than paint of the same colour, hence the extra saturation.
        return new float[]{(float) Math.pow(sum[0] / top, 1.35), (float) Math.pow(sum[1] / top, 1.35), (float) Math.pow(sum[2] / top, 1.35)};
    }

    private float[] glassColor(IBlockState state) {
        int[] px = pixels(state);
        if (px == null) return new float[]{.9f, .9f, .9f};
        float r = 0, g = 0, b = 0, n = 0;
        for (int c : px) {
            float a = (c >>> 24) / 255f;
            if (a < .1f) continue;
            r += linear(c >> 16 & 255);
            g += linear(c >> 8 & 255);
            b += linear(c & 255);
            n++;
        }
        float cover = n / px.length, top = Math.max(r, Math.max(g, b)), bright = n > 0 ? top / n : 1;
        if (top <= 0) return new float[]{cover > .5f ? .05f : .95f, cover > .5f ? .05f : .95f, cover > .5f ? .05f : .95f};
        // Dark glass (black, grey) takes brightness away as well, not only colour.
        float pass = .95f * Math.min(1, .12f + bright * 2.2f);
        float[] out = {r / top, g / top, b / top};
        for (int i = 0; i < 3; i++) out[i] = .95f + ((float) Math.pow(out[i], 1.7) * pass - .95f) * Math.min(1, cover * 1.05f);
        return out;
    }

    private float[] surfaceColor(IBlockState state) {
        Block block = state.getBlock();
        int[] px = block == Blocks.GRASS || state.getMaterial() == Material.LEAVES ? null : pixels(state);
        if (px == null) return mapColor(state);
        float r = 0, g = 0, b = 0, n = 0;
        for (int c : px) {
            if ((c >>> 24) < 40) continue;
            r += linear(c >> 16 & 255);
            g += linear(c >> 8 & 255);
            b += linear(c & 255);
            n++;
        }
        return n == 0 ? mapColor(state) : new float[]{r / n * .85f, g / n * .85f, b / n * .85f};
    }

    private static float[] mapColor(IBlockState state) {
        int c = 0x707070;
        try {
            MapColor m = state.getMapColor(Minecraft.getMinecraft().world, net.minecraft.util.math.BlockPos.ORIGIN);
            if (m != null && m.colorValue != 0) c = m.colorValue;
        } catch (RuntimeException ignored) {} // wants a real place in the world
        return new float[]{linear(c >> 16 & 255) * .6f, linear(c >> 8 & 255) * .6f, linear(c & 255) * .6f};
    }

    private static float linear(int c) { return (float) Math.pow(c / 255.0, 2.2); }

    /** First frame of the block's main texture, from the file: some mods free the copy kept in memory. */
    private int[] pixels(IBlockState state) {
        TextureAtlasSprite sprite = Minecraft.getMinecraft().getBlockRendererDispatcher().getBlockModelShapes().getTexture(state);
        if (sprite == null || sprite.getIconName().equals("missingno")) return null;
        if (sprite instanceof com.electrifiedded.archaiclib.haev.client.config.GothicSprite g) return g.small();
        return pixels.computeIfAbsent(sprite.getIconName(), n -> {
            ResourceLocation at = new ResourceLocation(n);
            try (InputStream in = Minecraft.getMinecraft().getResourceManager()
                    .getResource(new ResourceLocation(at.getNamespace(), "textures/" + at.getPath() + ".png")).getInputStream()) {
                BufferedImage img = ImageIO.read(in);
                int side = Math.min(img.getWidth(), img.getHeight()), step = Math.max(1, side / 32), k = 0, across = side / step;
                int[] out = new int[across * across];
                for (int y = 0; y < across; y++) for (int x = 0; x < across; x++) out[k++] = img.getRGB(x * step, y * step);
                return out;
            } catch (Exception e) {
                int[][] kept = sprite.getFrameCount() > 0 ? sprite.getFrameTextureData(0) : null;
                return kept == null || kept.length == 0 ? null : kept[0];
            }
        });
    }
}

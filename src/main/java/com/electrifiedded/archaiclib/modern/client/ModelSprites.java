package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;

import java.util.*;
import java.util.function.UnaryOperator;

/** A baked model with other sprites: one template for every kind of wood, stone... */
public final class ModelSprites {
    private ModelSprites() {}

    public static TextureAtlasSprite sprite(String path) { return Minecraft.getMinecraft().getTextureMapBlocks().getAtlasSprite(path); }

    private static final Set<String> MORE = new LinkedHashSet<>();
    /** sprites that no model names, e.g. for scrolling textures; in preInit */
    public static synchronized void stitch(String... paths) {
        events();
        MORE.addAll(Arrays.asList(paths));
    }

    private static final Set<String> TALL = new LinkedHashSet<>();
    /** the same for sprites that are not square */
    public static synchronized void stitchTall(String... paths) {
        events();
        TALL.addAll(Arrays.asList(paths));
    }

    private static void events() {
        if (MORE.isEmpty() && TALL.isEmpty()) net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(Events.class);
    }

    /**
     * Draws a mesh made with one sprite with a part of another one of the same scale: moves the texture.
     * @param u,v 0..1 of the other sprite
     */
    public static void moved(TextureAtlasSprite from, TextureAtlasSprite to, double u, double v, Runnable draw) {
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate(to.getMinU() - from.getMinU() + u * (to.getMaxU() - to.getMinU()), to.getMinV() - from.getMinV() + v * (to.getMaxV() - to.getMinV()), 0);
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_MODELVIEW);
        draw.run();
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_TEXTURE);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_MODELVIEW);
    }

    public static final class Events {
        @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
        public static void textures(net.minecraftforge.client.event.TextureStitchEvent.Pre e) {
            for (String p : MORE) e.getMap().registerSprite(new net.minecraft.util.ResourceLocation(p));
            for (String p : TALL) e.getMap().setTextureEntry(new TallSprite(p));
            // Forge leaves out fluids that no model shows; FluidBox draws any
            for (net.minecraftforge.fluids.Fluid f : net.minecraftforge.fluids.FluidRegistry.getRegisteredFluids().values()) {
                if (f.getStill() != null) e.getMap().registerSprite(f.getStill());
                if (f.getFlowing() != null) e.getMap().registerSprite(f.getFlowing());
            }
        }
    }

    /** what the block shows on this side */
    public static TextureAtlasSprite of(IBlockState s, EnumFacing side) {
        IBakedModel m = Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(s);
        List<BakedQuad> q = m.getQuads(s, side, 0);
        if (!q.isEmpty()) return q.get(0).getSprite();
        for (BakedQuad b : m.getQuads(s, null, 0)) if (b.getFace() == side) return b.getSprite();
        return m.getParticleTexture();
    }

    /** @param to null for sprites that stay */
    public static IBakedModel swap(IBakedModel m, UnaryOperator<TextureAtlasSprite> to) {
        Map<EnumFacing, List<BakedQuad>> faces = new EnumMap<>(EnumFacing.class);
        for (EnumFacing f : EnumFacing.VALUES) faces.put(f, swap(m.getQuads(null, f, 0), to));
        TextureAtlasSprite p = m.getParticleTexture(), n = to.apply(p);
        return new SimpleBakedModel(swap(m.getQuads(null, null, 0), to), faces, m.isAmbientOcclusion(), m.isGui3d(), n == null ? p : n, m.getItemCameraTransforms(), m.getOverrides());
    }

    private static List<BakedQuad> swap(List<BakedQuad> l, UnaryOperator<TextureAtlasSprite> to) {
        List<BakedQuad> r = new ArrayList<>(l.size());
        for (BakedQuad q : l) { TextureAtlasSprite s = to.apply(q.getSprite()); r.add(s == null || s == q.getSprite() ? q : new BakedQuadRetextured(q, s)); }
        return r;
    }
}

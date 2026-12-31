package com.electrifiedded.archaiclib.hyg;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.entity.Entity;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.opengl.GL11;

/**
 * Entry point for all vegetation rendering.
 *
 * Preferred path: {@code MixinEntityRenderer} calls {@link #renderFromHook} right after the vanilla
 * CUTOUT terrain layer, so vegetation is drawn together with opaque terrain — water, stained glass,
 * particles, rain and clouds are then correctly drawn over / blended with it.
 * Fallback: if the hook didn't run (mixin unavailable), render in RenderWorldLastEvent.
 */
@Mod.EventBusSubscriber(value = Side.CLIENT, modid = Tags.MOD_ID)
public final class VegetationPipeline {

    public static final GrassRenderer GRASS = new GrassRenderer();
    public static final CattailRenderer CATTAILS = new CattailRenderer();
    public static final VineRenderer VINES = new VineRenderer();
    private static final AbstractVegetationRenderer[] RENDERERS = {GRASS, CATTAILS, VINES};

    private static boolean renderedThisPass = false;

    private VegetationPipeline() {}

    /** Called from the EntityRenderer mixin after the CUTOUT block layer. */
    public static void renderFromHook(float partialTicks) {
        renderedThisPass = true;
        renderAll(partialTicks);
    }

    @SubscribeEvent
    public static void onRenderWorldLast(RenderWorldLastEvent event) {
        if (!renderedThisPass) renderAll(event.getPartialTicks());
        renderedThisPass = false;
    }

    /**
     * hetsom ingest marks fresh columns for render directly through ViewFrustum (RenderMarks), bypassing
     * markBlockRangeForRenderUpdate, so BlockChangeWatcher never sees them. Rebuild the column and its neighbours
     * (their border lighting and readiness depend on it) when a client chunk arrives.
     */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!event.getWorld().isRemote) return;
        int cx = event.getChunk().x, cz = event.getChunk().z;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                markChunkDirty(cx + dx, cz + dz);
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!event.getWorld().isRemote) return;
        int cx = event.getChunk().x, cz = event.getChunk().z;
        for (AbstractVegetationRenderer r : RENDERERS) r.onChunkUnload(cx, cz);
    }

    public static void reload() {
        for (AbstractVegetationRenderer r : RENDERERS) r.reload();
    }

    public static void markChunkDirty(int cx, int cz) {
        for (AbstractVegetationRenderer r : RENDERERS) r.markChunkDirty(cx, cz);
    }

    public static void clear() {
        for (AbstractVegetationRenderer r : RENDERERS) r.clear();
        TrampleMap.clear();
    }

    private static void renderAll(float pt) {
        if (!com.electrifiedded.archaiclib.config.Modules.grass) return;
        // the standalone mod draws the same vegetation: never draw it twice
        if (net.minecraftforge.fml.common.Loader.isModLoaded("hyg")) return;

        GrassConfig.migrate();
        Minecraft mc = Minecraft.getMinecraft();
        Entity view = mc.getRenderViewEntity();
        if (view == null || mc.world == null) return;

        boolean any = false;
        for (AbstractVegetationRenderer r : RENDERERS) any |= r.isEnabled();
        if (!any) return;

        mc.profiler.startSection("hyg_vegetation");
        FrameEnv.capture(mc, view, pt);

        Frustum frustum = null;
        if (GrassConfig.grass.enableFrustumCulling) {
            frustum = new Frustum();
            frustum.setPosition(FrameEnv.camX, FrameEnv.camY, FrameEnv.camZ);
        }

        // ── state ──
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        GlStateManager.disableCull();
        GlStateManager.disableBlend();
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.depthMask(true);

        mc.entityRenderer.enableLightmap();                       // unit 1
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit + 2);
        GlStateManager.bindTexture(TrampleMap.getTextureId());    // unit 2
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit + 3);
        GlStateManager.bindTexture(GrassConfig.grass.renderStyle == 1
                ? PixelGrassAtlas.getTextureId() : GrassNoise.getTextureId()); // unit 3
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);

        for (AbstractVegetationRenderer r : RENDERERS) {
            if (r.isEnabled()) r.render(frustum);
        }

        // ── restore ──
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit + 3);
        GlStateManager.bindTexture(0);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit + 2);
        GlStateManager.bindTexture(0);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        mc.entityRenderer.disableLightmap();

        GlStateManager.enableCull();
        GlStateManager.depthMask(depthMask);
        GlStateManager.color(1f, 1f, 1f, 1f);
        mc.profiler.endSection();
    }
}

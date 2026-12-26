package com.electrifiedded.archaiclib.modern.geo.client;

import com.electrifiedded.archaiclib.compat.ExterminatusCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.function.Function;

/** 1.20 RenderType.eyes on a geo model: additive, unlit, fullbright, no depth write; Exterminatus eyes stage. */
@SideOnly(Side.CLIENT)
public class LayerGeoGlow<T extends EntityLivingBase> implements LayerRenderer<T> {
    private static final boolean DEBUG = Boolean.getBoolean("archaiclib.debugGlow");
    private static boolean logged;
    private final RenderGeoEntity<T> renderer;
    private final Function<T, ResourceLocation> texture;

    private final RenderGeoEntity.Alpha<T> alpha;

    public LayerGeoGlow(RenderGeoEntity<T> renderer, Function<T, ResourceLocation> texture) { this(renderer, texture, null); }

    /** alpha (null = 1) fades the glow in and out */
    public LayerGeoGlow(RenderGeoEntity<T> renderer, Function<T, ResourceLocation> texture, RenderGeoEntity.Alpha<T> alpha) {
        this.renderer = renderer; this.texture = texture; this.alpha = alpha;
    }

    @Override
    public void doRenderLayer(T e, float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks, float netHeadYaw, float headPitch, float scale) {
        ResourceLocation base = texture.apply(e);
        if (base == null) return;
        ResourceLocation tex = renderer.design(base);
        if (tex == null) return;
        float a = alpha == null ? 1f : Math.min(1f, alpha.get(e));
        if (a <= 0) return;
        float oldX = OpenGlHelper.lastBrightnessX, oldY = OpenGlHelper.lastBrightnessY;
        boolean shaders = ExterminatusCompat.shadersActive();
        if (shaders) ExterminatusCompat.beginStage(ExterminatusCompat.STAGE_EYES);
        try {
            drawGlow(e, tex, shaders, a);
        } finally {
            if (shaders) ExterminatusCompat.endStage(ExterminatusCompat.STAGE_EYES);
            else Minecraft.getMinecraft().entityRenderer.enableLightmap();
            Minecraft.getMinecraft().entityRenderer.setupFogColor(false);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY);
            GlStateManager.depthMask(true);
            GlStateManager.enableLighting();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }

    private void drawGlow(T e, ResourceLocation tex, boolean shaders, float a) {
        renderer.bindTexture(tex);
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);
        // Set both UV2 components after the pack has switched to the eyes program.
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f);
        GlStateManager.color(1f, 1f, 1f, a);
        if (DEBUG) { GlStateManager.color(0f, 1f, 0f, 1f); if (!logged) { logged = true; com.electrifiedded.archaiclib.ExampleMod.LOGGER.info("[GlowDebug] layer drawn for {}, exterminatus={}", e, ExterminatusCompat.present()); } }
        Minecraft.getMinecraft().entityRenderer.setupFogColor(true);
        if (!shaders) Minecraft.getMinecraft().entityRenderer.disableLightmap();
        renderer.renderGeo();
    }

    @Override
    public boolean shouldCombineTextures() { return false; }
}

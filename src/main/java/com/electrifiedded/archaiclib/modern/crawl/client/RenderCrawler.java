package com.electrifiedded.archaiclib.modern.crawl.client;

import com.electrifiedded.archaiclib.compat.ExterminatusCompat;
import com.electrifiedded.archaiclib.modern.crawl.EntityCrawler;
import com.electrifiedded.archaiclib.modern.mesh.client.IksmModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.function.BiFunction;

/** Draws an {@link EntityCrawler}: an .iksm mesh posed by its {@link CrawlVisual}, with an optional glow texture. */
@SideOnly(Side.CLIENT)
public class RenderCrawler<T extends EntityCrawler> extends Render<T> {
    private final ResourceLocation mesh, texture, glow;
    private final BiFunction<T, IksmModel, CrawlVisual<T>> visual;
    private boolean failed;

    /** the visual is made once per entity; {@code glow} may be null */
    public RenderCrawler(RenderManager m, ResourceLocation mesh, ResourceLocation texture, ResourceLocation glow, BiFunction<T, IksmModel, CrawlVisual<T>> visual) {
        super(m);
        this.mesh = mesh; this.texture = texture; this.glow = glow; this.visual = visual;
        shadowSize = 0;
    }

    @Override protected ResourceLocation getEntityTexture(T e) { return texture; }

    /** 0..1 brightness of the glow */
    protected float glow(T e, float pt) { return 1; }

    /** blocks it has sunk into the ground after death */
    protected float sink(T e, float pt) { return e.deathTime == 0 ? 0 : Math.max(0, (e.deathTime + pt - e.deathLength() + 25) / 25f) * 0.6f * (0.7f + e.bodyHeight()); }

    @Override
    @SuppressWarnings("unchecked")
    public void doRender(T e, double x, double y, double z, float yaw, float pt) {
        if (failed) return;
        IksmModel model;
        CrawlVisual<T> v;
        try {
            model = IksmModel.get(mesh);
            v = (CrawlVisual<T>) e.visual;
            if (v == null) e.visual = v = visual.apply(e, model);
        } catch (RuntimeException ex) {
            failed = true;
            com.electrifiedded.archaiclib.ExampleMod.LOGGER.error("Cannot draw " + e, ex);
            return;
        }
        v.update(e.lastTickPosX + (e.posX - e.lastTickPosX) * pt, e.lastTickPosY + (e.posY - e.lastTickPosY) * pt, e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * pt, pt);
        model.mesh.skin(v.pose.world);
        model.upload();

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y - sink(e, pt), z);
        GlStateManager.disableCull();
        GlStateManager.enableRescaleNormal();
        GlStateManager.color(1, 1, 1, 1);
        float hurt = e.hurtTime > 0 && e.deathTime == 0 ? 0.55f : 1;
        model.draw(texture, 1, hurt, hurt);
        float g = glow == null ? 0 : glow(e, pt);
        if (g > 0.01f) drawGlow(model, g);
        GlStateManager.enableCull();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.doRender(e, x, y, z, yaw, pt);
    }

    private void drawGlow(IksmModel model, float strength) {
        float ox = OpenGlHelper.lastBrightnessX, oy = OpenGlHelper.lastBrightnessY;
        boolean shaders = ExterminatusCompat.shadersActive();
        Minecraft mc = Minecraft.getMinecraft();
        if (shaders) ExterminatusCompat.beginStage(ExterminatusCompat.STAGE_EYES);
        try {
            GlStateManager.enableBlend();
            GlStateManager.disableAlpha();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);
            GlStateManager.depthFunc(515);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f);
            mc.entityRenderer.setupFogColor(true);
            if (!shaders) mc.entityRenderer.disableLightmap();
            model.drawGlow(glow, strength);
        } finally {
            if (shaders) ExterminatusCompat.endStage(ExterminatusCompat.STAGE_EYES);
            else mc.entityRenderer.enableLightmap();
            mc.entityRenderer.setupFogColor(false);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, ox, oy);
            GlStateManager.depthMask(true);
            GlStateManager.enableLighting();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.color(1, 1, 1, 1);
        }
    }
}

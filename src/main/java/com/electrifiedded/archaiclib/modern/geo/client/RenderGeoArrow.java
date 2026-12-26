package com.electrifiedded.archaiclib.modern.geo.client;

import com.electrifiedded.archaiclib.modern.geo.GeoModel;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** arrow with a model of its own, turned the way MCreator's projectile renderers do it (yaw - 90, 90 + pitch) */
@SideOnly(Side.CLIENT)
public class RenderGeoArrow<T extends Entity> extends Render<T> {
    private final ResourceLocation model, texture;

    public RenderGeoArrow(RenderManager rm, ResourceLocation model, ResourceLocation texture) {
        super(rm);
        this.model = model;
        this.texture = texture;
        com.electrifiedded.archaiclib.modern.client.ClientWarmup.task(() -> { GeoModel m = GeoResources.model(model); if (m != null) GeoRenderer.warm(m); });
    }

    @Override protected ResourceLocation getEntityTexture(T e) { return texture; }

    @Override
    public void doRender(T e, double x, double y, double z, float yaw, float pt) {
        GeoModel m = GeoResources.model(model);
        if (m == null) return;
        bindEntityTexture(e);
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y, (float) z);
        GlStateManager.rotate(e.prevRotationYaw + (e.rotationYaw - e.prevRotationYaw) * pt - 90f, 0f, 1f, 0f);
        GlStateManager.rotate(90f + e.prevRotationPitch + (e.rotationPitch - e.prevRotationPitch) * pt, 0f, 0f, 1f);
        GlStateManager.enableRescaleNormal();
        GeoRenderer.renderInModelSpace(m, null);
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.doRender(e, x, y, z, yaw, pt);
    }
}

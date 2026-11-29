package com.electrifiedded.archaiclib.legacy.client;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderLiving;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * {@code RenderLiving} with the 1.7.10 render-pass API, so ported renderers keep their
 * {@code shouldRenderPass(entity, pass, partialTicks)} / {@code setRenderPassModel(model)} /
 * {@code inheritRenderPass} code (glowing eyes, armour/energy overlays, "noise" shells...).
 * <p>The 1.7 pass loop (passes 0..3) runs as a layer after the main model, exactly like 1.7
 * {@code RendererLivingEntity.doRender}: a positive return renders {@link #renderPassModel};
 * {@code (ret & 0xF0) == 16} first renders the inherit pass. GL state is reset after every pass.
 */
@SideOnly(Side.CLIENT)
public abstract class LegacyRenderLivingBase<T extends EntityLiving> extends RenderLiving<T> {

    /** 1.7 {@code renderPassModel}. */
    protected ModelBase renderPassModel;

    protected LegacyRenderLivingBase(RenderManager manager, ModelBase model, float shadowSize) {
        super(manager, model, shadowSize);
        addLayer(new PassLayer());
    }

    /** 1.7 {@code setRenderPassModel}. */
    protected void setRenderPassModel(ModelBase model) {
        this.renderPassModel = model;
    }

    /** 1.7 hook; return -1 (or 0) to skip the pass, 1 to render {@link #renderPassModel}. */
    protected int shouldRenderPass(EntityLivingBase entity, int pass, float partialTicks) {
        return -1;
    }

    /** 1.7 {@code func_82408_c}: called before the extra render when {@code (shouldRenderPass & 0xF0) == 16}. */
    protected void func_82408_c(EntityLivingBase entity, int pass, float partialTicks) {
    }

    /**
     * 1.7 {@code inheritRenderPass}: 1.7 used it to decide whether a pass also gets the red hurt flash. 1.12 has no
     * such overlay pass, so it is only kept for ported overrides (return value ignored).
     */
    protected int inheritRenderPass(EntityLivingBase entity, int pass, float partialTicks) {
        return shouldRenderPass(entity, pass, partialTicks);
    }

    private final class PassLayer implements LayerRenderer<T> {
        @Override
        public void doRenderLayer(T entity, float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
                                  float netHeadYaw, float headPitch, float scale) {
            for (int pass = 0; pass < 4; pass++) {
                GlStateManager.pushMatrix();
                int j = shouldRenderPass(entity, pass, partialTicks);
                if (j > 0 && renderPassModel != null) {
                    renderPassModel.swingProgress = getSwingProgress(entity, partialTicks);
                    renderPassModel.isRiding = entity.isRiding();
                    renderPassModel.isChild = entity.isChild();
                    renderPassModel.setLivingAnimations(entity, limbSwing, limbSwingAmount, partialTicks);
                    if ((j & 240) == 16) {
                        func_82408_c(entity, pass, partialTicks);
                        renderPassModel.render(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, scale);
                    }
                    renderPassModel.render(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, scale);
                }
                // 1.7 state reset after every pass
                GlStateManager.matrixMode(GL11.GL_TEXTURE);
                GlStateManager.loadIdentity();
                GlStateManager.matrixMode(GL11.GL_MODELVIEW);
                GlStateManager.disableBlend();
                GlStateManager.enableAlpha();
                GlStateManager.enableLighting();
                GlStateManager.depthMask(true);
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                GlStateManager.popMatrix();
            }
            bindEntityTexture(entity);
        }

        @Override
        public boolean shouldCombineTextures() {
            return false;
        }
    }
}

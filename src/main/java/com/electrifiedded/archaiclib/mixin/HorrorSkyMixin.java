package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.shader.HorrorPass;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockRenderLayer;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A black sky: whatever ends up on it (rain, particles, beams) can then be told apart from it. No depth from water and glass. */
@Mixin(RenderGlobal.class)
public abstract class HorrorSkyMixin {
    @Inject(method = "renderSky(FI)V", at = @At("HEAD"), cancellable = true)
    private void archaiclib$blackSky(float partialTicks, int pass, CallbackInfo ci) {
        if (!HorrorPass.ownSky()) return;
        GlStateManager.clearColor(0, 0, 0, 0);
        GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT);
        ci.cancel();
    }

    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void archaiclib$beforeEntities(CallbackInfo ci) {
        com.electrifiedded.archaiclib.haev.client.shader.Upscale.beforeEntities();
    }

    /**
     * Water and glass must not write depth, or there is nothing behind them to light. Hydra Dominatus leaves depth
     * writes on when it has no far terrain to draw.
     */
    @Inject(method = "renderBlockLayer(Lnet/minecraft/util/BlockRenderLayer;DILnet/minecraft/entity/Entity;)I", at = @At("HEAD"))
    private void archaiclib$noDepth(BlockRenderLayer layer, double partialTicks, int pass, Entity entity, CallbackInfoReturnable<Integer> ci) {
        if (layer != BlockRenderLayer.TRANSLUCENT || !HorrorPass.drawing()) return;
        GlStateManager.depthMask(false);
        GL11.glDepthMask(false);
    }
}

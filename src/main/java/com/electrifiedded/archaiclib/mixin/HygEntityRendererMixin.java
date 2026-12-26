package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.hyg.VegetationPipeline;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws vegetation right after the CUTOUT terrain layer (ordinal 2 of renderBlockLayer:
 * SOLID, CUTOUT_MIPPED, CUTOUT, TRANSLUCENT), i.e. together with the opaque world.
 * If this injection fails to apply, VegetationPipeline falls back to RenderWorldLastEvent.
 */
@Mixin(EntityRenderer.class)
public abstract class HygEntityRendererMixin {

    @Inject(
            method = "renderWorldPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderGlobal;renderBlockLayer(Lnet/minecraft/util/BlockRenderLayer;DILnet/minecraft/entity/Entity;)I",
                    ordinal = 2,
                    shift = At.Shift.AFTER
            ),
            require = 0
    )
    private void hyg$renderVegetation(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        VegetationPipeline.renderFromHook(partialTicks);
    }
}

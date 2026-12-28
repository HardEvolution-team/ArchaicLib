package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.shader.Upscale;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Occlusion culling takes the depth buffer for one of the size of the window, and sets that viewport again, unless a shader pack is on. */
@Pseudo
@Mixin(targets = "com.exterminatus.client.render.terrain.cull.HiZ", remap = false)
public abstract class ExterminatusHiZMixin {
    @ModifyExpressionValue(method = "capture(DDDZ)V", require = 0, remap = false,
            at = @At(value = "INVOKE", target = "Lcom/exterminatus/api/ShaderPipeline;active()Z", remap = false))
    private static boolean archaiclib$small(boolean pack) { return pack || Upscale.running(); }
}

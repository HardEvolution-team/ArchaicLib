package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.shader.Upscale;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The upscaler needs the depth of the world and of the hand in one picture, so it is not cleared in between. */
@Pseudo
@Mixin(targets = "com.exterminatus.api.WorldPasses", remap = false)
public abstract class ExterminatusPassesMixin {
    @Inject(method = "beforeHandClear", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$keepDepth(CallbackInfoReturnable<Boolean> ci) {
        if (Upscale.running()) ci.setReturnValue(false);
    }
}

package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.modern.entity.EntityScaleClient;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityScaleReachMixin {
    @Inject(method = "getMouseOver", at = @At("TAIL"))
    private void archaiclib$reach(float partial, CallbackInfo ci) {
        EntityScaleClient.reach(partial);
    }
}

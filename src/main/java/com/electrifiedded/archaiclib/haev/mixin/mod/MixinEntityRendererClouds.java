package com.electrifiedded.archaiclib.haev.mixin.mod;

import com.electrifiedded.archaiclib.haev.client.explosion.ExplosionFx;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Explosion particles soft-test against scene depth; take that snapshot before clouds overwrite it. */
@Mixin(EntityRenderer.class)
public abstract class MixinEntityRendererClouds {
    @Inject(method = "renderCloudsCheck", at = @At("HEAD"))
    private void haev$beforeClouds(CallbackInfo ci) {
        ExplosionFx.beforeClouds();
    }
}

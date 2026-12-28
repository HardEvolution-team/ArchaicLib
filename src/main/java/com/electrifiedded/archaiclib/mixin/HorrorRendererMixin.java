package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.shader.HorrorPass;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives {@link HorrorPass} an unlit, fogless world to light by itself. */
@Mixin(EntityRenderer.class)
public abstract class HorrorRendererMixin {
    @Shadow @Final private DynamicTexture lightmapTexture;
    @Shadow @Final private int[] lightmapColors;
    @Shadow private float farPlaneDistance;

    @Inject(method = "renderWorldPass", at = @At("HEAD"))
    private void archaiclib$beginWorld(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        HorrorPass.beginWorld(lightmapTexture.getGlTextureId(), lightmapColors);
    }

    @Inject(method = "renderWorldPass", at = @At("RETURN"))
    private void archaiclib$endWorld(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        HorrorPass.endWorld();
    }

    @Inject(method = "setupCameraTransform", at = @At("HEAD"))
    private void archaiclib$small(float partialTicks, int pass, CallbackInfo ci) {
        com.electrifiedded.archaiclib.haev.client.shader.Upscale.viewport();
    }

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void archaiclib$fog(int startCoords, float partialTicks, CallbackInfo ci) {
        HorrorPass.takeFog(farPlaneDistance);
    }

    @Inject(method = "renderCloudsCheck", at = @At("HEAD"), cancellable = true, require = 0)
    private void archaiclib$clouds(CallbackInfo ci) {
        if (HorrorPass.ownSky()) ci.cancel();
    }
}

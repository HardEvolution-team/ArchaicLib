package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.shader.Upscale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * What a shader pack tells Exterminatus while its world is drawn small, told for the Horror shader (see {@link Upscale}).
 * Not as a pack of its own: that would switch off everything Exterminatus does only without packs.
 */
@Pseudo
@Mixin(targets = "com.exterminatus.api.ShaderPipeline", remap = false)
public abstract class ExterminatusPipelineMixin {
    @Shadow(remap = false) public static int creating;

    @Inject(method = "mainTarget", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$target(int framebuffer, CallbackInfoReturnable<Integer> ci) {
        if (framebuffer == 0 || Upscale.redirect() == 0 || creating > 0) return;
        Framebuffer main = Minecraft.getMinecraft().getFramebuffer();
        if (main != null && framebuffer == main.framebufferObject) ci.setReturnValue(Upscale.redirect());
    }

    @Inject(method = "redirectMain", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$bind(Framebuffer framebuffer, boolean viewport, CallbackInfoReturnable<Boolean> ci) {
        if (Upscale.redirect() == 0 || creating > 0 || framebuffer != Minecraft.getMinecraft().getFramebuffer()) return;
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, Upscale.redirect());
        if (viewport) GlStateManager.viewport(0, 0, Upscale.scaled(framebuffer.framebufferWidth), Upscale.scaled(framebuffer.framebufferHeight));
        ci.setReturnValue(true);
    }

    @Inject(method = "redirecting", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$redirecting(CallbackInfoReturnable<Boolean> ci) {
        if (Upscale.redirect() != 0) ci.setReturnValue(true);
    }

    @Inject(method = "renderSize", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$size(int size, CallbackInfoReturnable<Integer> ci) {
        if (Upscale.running()) ci.setReturnValue(Upscale.scaled(size));
    }

    @Inject(method = "lineScale", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$lines(CallbackInfoReturnable<Float> ci) {
        if (Upscale.running()) ci.setReturnValue(Upscale.lineScale());
    }

    @Inject(method = "handDepth", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$handDepth(CallbackInfoReturnable<Float> ci) {
        if (Upscale.running()) ci.setReturnValue(Upscale.handDepth());
    }

    @Inject(method = "handMatrix", at = @At("HEAD"), require = 0, remap = false)
    private static void archaiclib$hand(int side, CallbackInfo ci) { Upscale.handMatrix(side); }

    @Inject(method = "beginStage", at = @At("HEAD"), require = 0, remap = false)
    private static void archaiclib$pace(int stage, CallbackInfo ci) { Upscale.pace(); }

    @Inject(method = "overlayStart", at = @At("HEAD"), require = 0, remap = false)
    private static void archaiclib$interface(CallbackInfo ci) { Upscale.beforeInterface(); }

    @Inject(method = "generating", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$frames(CallbackInfoReturnable<Integer> ci) {
        int frames = Upscale.generating();
        if (frames > 0) ci.setReturnValue(frames);
    }
}

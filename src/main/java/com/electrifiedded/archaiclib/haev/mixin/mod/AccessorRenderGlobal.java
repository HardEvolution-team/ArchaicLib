package com.electrifiedded.archaiclib.haev.mixin.mod;

import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.ViewFrustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** All render chunks (not only the camera-visible ones) for the shadow pass. */
@Mixin(RenderGlobal.class)
public interface AccessorRenderGlobal {
    @Accessor("viewFrustum")
    ViewFrustum haev$getViewFrustum();
}

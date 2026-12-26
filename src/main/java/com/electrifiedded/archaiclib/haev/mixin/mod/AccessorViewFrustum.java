package com.electrifiedded.archaiclib.haev.mixin.mod;

import net.minecraft.client.renderer.ViewFrustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Grid size of the render chunks, so the shadow pass can index the sections around the player directly. */
@Mixin(ViewFrustum.class)
public interface AccessorViewFrustum {
    @Accessor("countChunksX")
    int haev$countX();

    @Accessor("countChunksY")
    int haev$countY();

    @Accessor("countChunksZ")
    int haev$countZ();
}

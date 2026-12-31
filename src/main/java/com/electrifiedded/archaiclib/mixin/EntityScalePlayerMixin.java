package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.modern.entity.EntityScale;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A scaled player keeps its size. */
@Mixin(EntityPlayer.class)
public abstract class EntityScalePlayerMixin {
    @Inject(method = "updateSize", at = @At("HEAD"), cancellable = true, remap = false)
    private void archaiclib$scale(CallbackInfo ci) {
        if (EntityScale.sizePlayer((EntityPlayer) (Object) this)) ci.cancel();
    }
}

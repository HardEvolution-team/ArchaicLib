package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.legacy.sound.LegacyWavSounds;
import net.minecraft.client.audio.Sound;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Legacy .wav sound files (see {@link LegacyWavSounds}). */
@Mixin(Sound.class)
public abstract class SoundWavMixin {
    @Shadow public abstract ResourceLocation getSoundLocation();

    @Inject(method = "getSoundAsOggLocation", at = @At("HEAD"), cancellable = true)
    private void archaiclib$wav(CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation n = getSoundLocation();
        if (LegacyWavSounds.isWav(n)) cir.setReturnValue(new ResourceLocation(n.getNamespace(), "sounds/" + n.getPath() + ".wav"));
    }
}

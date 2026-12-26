package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.modern.advance.Awards;
import net.minecraft.advancements.*;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Adds the advancements that ports read from their original jars, see {@link Awards}. */
@Mixin(AdvancementManager.class)
public abstract class AdvancementManagerMixin {
    @Inject(method = "loadBuiltInAdvancements", at = @At("TAIL"))
    private void archaiclib$awards(Map<ResourceLocation, Advancement.Builder> map, CallbackInfo ci) { Awards.loadAll(map); }
}

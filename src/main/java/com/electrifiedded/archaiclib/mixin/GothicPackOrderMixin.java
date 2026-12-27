package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.config.GothicPack;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/** Texture packs of the library go above the player's resource packs and those of servers. */
@Mixin(SimpleReloadableResourceManager.class)
public abstract class GothicPackOrderMixin {
    @ModifyVariable(method = "reloadResources", at = @At("HEAD"), argsOnly = true)
    private List<IResourcePack> archaiclib$packsOnTop(List<IResourcePack> packs) { return GothicPack.onTop(packs); }
}

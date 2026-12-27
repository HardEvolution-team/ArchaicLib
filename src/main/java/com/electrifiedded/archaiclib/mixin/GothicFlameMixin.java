package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.config.GothicPack;
import net.minecraft.block.BlockFurnace;
import net.minecraft.block.BlockTorch;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The Gothic pack has flames of its own: the pixelated ones would hang in front of them. Smoke stays. */
@Mixin({BlockTorch.class, BlockFurnace.class})
public abstract class GothicFlameMixin {
    @Redirect(method = "randomDisplayTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;spawnParticle(Lnet/minecraft/util/EnumParticleTypes;DDDDDD[I)V"))
    private void archaiclib$flame(World world, EnumParticleTypes type, double x, double y, double z, double mx, double my, double mz, int[] more) {
        if (type != EnumParticleTypes.FLAME || !GothicPack.active()) world.spawnParticle(type, x, y, z, mx, my, mz, more);
    }
}

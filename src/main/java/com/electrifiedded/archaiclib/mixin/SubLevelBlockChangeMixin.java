package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.modern.sublevel.SubLevels;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sub-levels follow the blocks of their plots and of the ground under them. */
@Mixin(Chunk.class)
public abstract class SubLevelBlockChangeMixin {
    @Shadow @Final private World world;

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void archaiclib$changed(BlockPos pos, IBlockState state, CallbackInfoReturnable<IBlockState> cir) {
        if (!world.isRemote && cir.getReturnValue() != null) SubLevels.blockChanged(world, pos, state);
    }
}

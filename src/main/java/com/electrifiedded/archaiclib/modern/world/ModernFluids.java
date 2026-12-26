package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fluids.BlockFluidBase;
import net.minecraft.block.BlockLiquid;

/** 1.13+ FluidState questions about 1.12 blocks. */
public final class ModernFluids {
    private ModernFluids() {}

    /** direction of the flow, length 1 or 0; falling liquid beside something solid flows down */
    public static Vec3d flow(World w, BlockPos p) {
        if (!w.isBlockLoaded(p)) return Vec3d.ZERO;
        IBlockState s = w.getBlockState(p);
        if (s.getBlock() instanceof BlockLiquid) return s.getBlock().modifyAcceleration(w, p, null, Vec3d.ZERO);
        return s.getBlock() instanceof BlockFluidBase ? ((BlockFluidBase) s.getBlock()).getFlowVector(w, p) : Vec3d.ZERO;
    }
}

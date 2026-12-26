package com.electrifiedded.archaiclib.modern.recipe;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

/** A block that heats the one above it. */
public interface IHeater {
    int COLD = 0, WARM = 1, HEATED = 2, SUPERHEATED = 3;

    int heat(IBlockAccess w, BlockPos pos, IBlockState s);

    static int below(IBlockAccess w, BlockPos pos) {
        BlockPos p = pos.down();
        IBlockState s = w.getBlockState(p);
        return s.getBlock() instanceof IHeater ? ((IHeater) s.getBlock()).heat(w, p, s) : COLD;
    }
}

package com.electrifiedded.archaiclib.modern.goggles;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** A block of a larger structure whose information is told by the tile of another block. */
public interface IGoggleProxy {
    BlockPos infoSource(World w, BlockPos pos, IBlockState s);
}

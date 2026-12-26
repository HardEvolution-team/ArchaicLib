package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/**
 * Immutable snapshot of a block for building a fake preview world — a blockstate plus an
 * optional tile-entity. Ported from GregTech's {@code api.util.BlockInfo}; used by the 3D
 * multiblock preview so structures can be described and rendered without a real world.
 */
public class BlockInfo {

    public static final BlockInfo EMPTY = new BlockInfo(Blocks.AIR);

    private final IBlockState blockState;
    private final TileEntity tileEntity;

    public BlockInfo(Block block) {
        this(block.getDefaultState());
    }

    public BlockInfo(IBlockState blockState) {
        this(blockState, null);
    }

    public BlockInfo(IBlockState blockState, @Nullable TileEntity tileEntity) {
        if (tileEntity != null && !blockState.getBlock().hasTileEntity(blockState)) {
            throw new IllegalArgumentException("tile entity supplied for a block that has none");
        }
        this.blockState = blockState;
        this.tileEntity = tileEntity;
    }

    public IBlockState getBlockState() {
        return blockState;
    }

    @Nullable
    public TileEntity getTileEntity() {
        return tileEntity;
    }

    public void apply(World world, BlockPos pos) {
        world.setBlockState(pos, blockState);
        if (tileEntity != null) {
            world.setTileEntity(pos, tileEntity);
        }
    }
}

package com.electrifiedded.archaiclib.haev.api.multiblock.client.scene;

import com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.vecmath.Vector3f;

/**
 * A {@link DummyWorld} that records which positions were populated, tracks the structure's
 * bounding box, and supports a render filter (used to show a single layer at a time). Ported
 * from GregTech's {@code TrackedDummyWorld}.
 */
public class TrackedDummyWorld extends DummyWorld {

    public final Set<BlockPos> renderedBlocks = new HashSet<>();
    private Predicate<BlockPos> renderFilter;

    private final Vector3f minPos = new Vector3f(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
    private final Vector3f maxPos = new Vector3f(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);

    public void setRenderFilter(Predicate<BlockPos> renderFilter) {
        this.renderFilter = renderFilter;
    }

    public void addBlocks(Map<BlockPos, BlockInfo> blocks) {
        blocks.forEach(this::addBlock);
    }

    public void addBlock(BlockPos pos, BlockInfo blockInfo) {
        if (blockInfo.getBlockState().getBlock() == Blocks.AIR) return;
        this.renderedBlocks.add(pos);
        blockInfo.apply(this, pos);
    }

    @Nullable
    @Override
    public TileEntity getTileEntity(@Nonnull BlockPos pos) {
        if (renderFilter != null && !renderFilter.test(pos)) return null;
        return super.getTileEntity(pos);
    }

    @Nonnull
    @Override
    public IBlockState getBlockState(@Nonnull BlockPos pos) {
        if (renderFilter != null && !renderFilter.test(pos)) return Blocks.AIR.getDefaultState();
        return super.getBlockState(pos);
    }

    @Override
    public boolean setBlockState(@Nonnull BlockPos pos, @Nonnull IBlockState newState, int flags) {
        minPos.setX(Math.min(minPos.getX(), pos.getX()));
        minPos.setY(Math.min(minPos.getY(), pos.getY()));
        minPos.setZ(Math.min(minPos.getZ(), pos.getZ()));
        maxPos.setX(Math.max(maxPos.getX(), pos.getX()));
        maxPos.setY(Math.max(maxPos.getY(), pos.getY()));
        maxPos.setZ(Math.max(maxPos.getZ(), pos.getZ()));
        return super.setBlockState(pos, newState, flags);
    }

    public Vector3f getSize() {
        Vector3f r = new Vector3f();
        r.setX(maxPos.getX() - minPos.getX() + 1);
        r.setY(maxPos.getY() - minPos.getY() + 1);
        r.setZ(maxPos.getZ() - minPos.getZ() + 1);
        return r;
    }

    public Vector3f getMinPos() { return minPos; }
    public Vector3f getMaxPos() { return maxPos; }
}

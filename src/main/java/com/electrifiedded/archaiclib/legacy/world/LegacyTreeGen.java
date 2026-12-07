package com.electrifiedded.archaiclib.legacy.world;

import com.electrifiedded.archaiclib.legacy.block.LegacyMetaBlock;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.feature.WorldGenAbstractTree;

import java.util.Random;

/**
 * 1.7.10 {@code WorldGenAbstractTree} with int coordinates: implement {@link #generate(World, Random, int, int, int)},
 * place with {@link #setBlockAndNotifyAdequately(World, int, int, int, Block, int)} (meta as in 1.7). {@code doBlockNotify}
 * true = sapling growth (block updates), false = world generation.
 */
public abstract class LegacyTreeGen extends WorldGenAbstractTree {
    protected final boolean doBlockNotify;

    protected LegacyTreeGen(boolean doBlockNotify) {
        super(doBlockNotify);
        this.doBlockNotify = doBlockNotify;
    }

    public abstract boolean generate(World world, Random rand, int x, int y, int z);

    @Override
    public boolean generate(World world, Random rand, BlockPos pos) {
        return generate(world, rand, pos.getX(), pos.getY(), pos.getZ());
    }

    protected void setBlockAndNotifyAdequately(World world, int x, int y, int z, Block block, int meta) {
        setBlockAndNotifyAdequately(world, new BlockPos(x, y, z), LegacyMetaBlock.state(block, meta));
    }
}

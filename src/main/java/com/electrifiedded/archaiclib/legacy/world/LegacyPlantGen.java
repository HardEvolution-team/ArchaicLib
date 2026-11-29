package com.electrifiedded.archaiclib.legacy.world;

import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBush;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.gen.feature.WorldGenerator;

/**
 * 1.7 {@code WorldGenTallGrass(Block, meta)} / {@code WorldGenDeadBush(Block)} / {@code WorldGenFlowers(Block)} for
 * mod plants: 1.12's versions only place the vanilla blocks. Sinks through air/leaves, then scatters {@code tries}
 * plants that can stay ({@link BlockBush#canBlockStay}, else {@link Block#canPlaceBlockAt}).
 */
public class LegacyPlantGen extends WorldGenerator {

    private final IBlockState state;
    private final int tries;
    private final int spreadY;

    @SuppressWarnings("deprecation")
    public LegacyPlantGen(Block block, int meta, int tries, int spreadY) {
        this.state = block.getStateFromMeta(meta);
        this.tries = tries;
        this.spreadY = spreadY;
    }

    /** 1.7 WorldGenTallGrass(block, meta): 128 tries. */
    public static LegacyPlantGen tallGrass(Block block, int meta) { return new LegacyPlantGen(block, meta, 128, 4); }
    /** 1.7 WorldGenDeadBush(block): 4 tries. */
    public static LegacyPlantGen deadBush(Block block) { return new LegacyPlantGen(block, 0, 4, 4); }
    /** 1.7 WorldGenFlowers(block[, meta]): 64 tries. */
    public static LegacyPlantGen flowers(Block block, int meta) { return new LegacyPlantGen(block, meta, 64, 4); }

    @Override
    public boolean generate(World world, Random rand, BlockPos pos) {
        for (IBlockState s = world.getBlockState(pos); (s.getBlock().isAir(s, world, pos) || s.getBlock().isLeaves(s, world, pos)) && pos.getY() > 0; s = world.getBlockState(pos)) {
            pos = pos.down();
        }
        Block b = state.getBlock();
        for (int i = 0; i < tries; i++) {
            BlockPos p = pos.add(rand.nextInt(8) - rand.nextInt(8), rand.nextInt(spreadY) - rand.nextInt(spreadY), rand.nextInt(8) - rand.nextInt(8));
            if (!world.isAirBlock(p) || p.getY() <= 0 || p.getY() >= 255) continue;
            boolean ok = b instanceof BlockBush ? ((BlockBush) b).canBlockStay(world, p, state) : b.canPlaceBlockAt(world, p);
            if (ok) world.setBlockState(p, state, 2);
        }
        return true;
    }
}

package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockBush;
import net.minecraft.block.IGrowable;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.world.gen.feature.WorldGenerator;

import java.util.Random;
import java.util.function.Supplier;

/** 1.20 SaplingBlock: stage 0|1, grows the given tree (e.g. ModernFeatures / ModernTemplate tree) on random tick and bone meal. */
public class ModernSapling extends BlockBush implements IGrowable {
    public static final PropertyInteger STAGE = PropertyInteger.create("stage", 0, 1);
    private static final AxisAlignedBB BOX = ModernBlock.box(2, 0, 2, 14, 12, 14);
    private final Supplier<WorldGenerator> tree;
    public ModernSapling(ModernSpec s, Supplier<WorldGenerator> tree) {
        super(s.material, s.color);
        this.tree = tree;
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
        setTickRandomly(true);
        setDefaultState(blockState.getBaseState().withProperty(STAGE, 0));
    }
    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, STAGE); }
    @Override public IBlockState getStateFromMeta(int m) { return getDefaultState().withProperty(STAGE, m & 1); }
    @Override public int getMetaFromState(IBlockState s) { return s.getValue(STAGE); }
    @Override public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return BOX; }

    @Override
    public void updateTick(World w, BlockPos pos, IBlockState s, Random r) {
        super.updateTick(w, pos, s, r);
        if (!w.isRemote && w.getLightFromNeighbors(pos.up()) >= 9 && r.nextInt(7) == 0) grow(w, r, pos, s);
    }

    @Override public boolean canGrow(World w, BlockPos p, IBlockState s, boolean client) { return true; }
    @Override public boolean canUseBonemeal(World w, Random r, BlockPos p, IBlockState s) { return w.rand.nextFloat() < 0.45; }

    @Override
    public void grow(World w, Random r, BlockPos pos, IBlockState s) {
        if (s.getValue(STAGE) == 0) { w.setBlockState(pos, s.withProperty(STAGE, 1), 4); return; }
        if (!net.minecraftforge.event.terraingen.TerrainGen.saplingGrowTree(w, r, pos)) return;
        WorldGenerator g = tree.get();
        if (g == null) return;
        w.setBlockState(pos, Blocks.AIR.getDefaultState(), 4);
        if (!g.generate(w, r, pos)) w.setBlockState(pos, s, 4);
    }
}

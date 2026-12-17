package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockLeaves;
import net.minecraft.block.BlockPlanks;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Random;
import java.util.function.Supplier;

/** 1.20 LeavesBlock: decays like 1.12 leaves, drops the given sapling (1/20), always cutout (1.20 look). */
public class ModernLeaves extends BlockLeaves {
    private Supplier<Item> sapling = () -> Item.getItemFromBlock(net.minecraft.init.Blocks.AIR);
    public ModernLeaves(ModernSpec s) {
        super();
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
        setDefaultState(blockState.getBaseState().withProperty(CHECK_DECAY, true).withProperty(DECAYABLE, true));
        leavesFancy = true;
    }
    public ModernLeaves sapling(Supplier<Item> i) { sapling = i; return this; }
    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, CHECK_DECAY, DECAYABLE); }
    @Override public IBlockState getStateFromMeta(int m) { return getDefaultState().withProperty(DECAYABLE, (m & 4) == 0).withProperty(CHECK_DECAY, (m & 8) > 0); }
    @Override public int getMetaFromState(IBlockState s) { return (!s.getValue(DECAYABLE) ? 4 : 0) | (s.getValue(CHECK_DECAY) ? 8 : 0); }
    @Override public BlockPlanks.EnumType getWoodType(int meta) { return BlockPlanks.EnumType.OAK; }
    @Override public Item getItemDropped(IBlockState s, Random r, int f) { return sapling.get(); }
    @Override public int damageDropped(IBlockState s) { return 0; }
    @Override public NonNullList<ItemStack> onSheared(ItemStack item, IBlockAccess w, BlockPos pos, int fortune) { return NonNullList.withSize(1, new ItemStack(this)); }
    @Override public boolean isOpaqueCube(IBlockState s) { return false; }
    @SideOnly(Side.CLIENT) @Override public BlockRenderLayer getRenderLayer() { return BlockRenderLayer.CUTOUT_MIPPED; }
    @Override protected void dropApple(net.minecraft.world.World w, BlockPos p, IBlockState s, int chance) {}
}

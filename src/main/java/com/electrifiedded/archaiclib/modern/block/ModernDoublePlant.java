package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockBush;
import net.minecraft.block.properties.PropertyEnum;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Random;

/** 1.20 DoublePlantBlock / TallFlowerBlock: half=lower|upper. */
public class ModernDoublePlant extends BlockBush {
    public static final PropertyEnum<ModernProps.Half> HALF = PropertyEnum.create("half", ModernProps.Half.class);
    public ModernDoublePlant(ModernSpec s) {
        super(s.material, s.color);
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
        setDefaultState(blockState.getBaseState().withProperty(HALF, ModernProps.Half.LOWER));
    }
    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, HALF); }
    @Override public IBlockState getStateFromMeta(int m) { return getDefaultState().withProperty(HALF, (m & 1) == 1 ? ModernProps.Half.UPPER : ModernProps.Half.LOWER); }
    @Override public int getMetaFromState(IBlockState s) { return s.getValue(HALF).ordinal(); }

    @Override
    public boolean canPlaceBlockAt(World w, BlockPos pos) { return super.canPlaceBlockAt(w, pos) && w.isAirBlock(pos.up()); }

    @Override
    public boolean canBlockStay(World w, BlockPos pos, IBlockState s) {
        if (s.getBlock() != this) return super.canBlockStay(w, pos, s);
        if (s.getValue(HALF) == ModernProps.Half.UPPER) return w.getBlockState(pos.down()).getBlock() == this;
        IBlockState up = w.getBlockState(pos.up());
        return up.getBlock() == this && super.canBlockStay(w, pos, s);
    }

    @Override
    protected void checkAndDropBlock(World w, BlockPos pos, IBlockState s) {
        if (!canBlockStay(w, pos, s)) {
            boolean upper = s.getValue(HALF) == ModernProps.Half.UPPER;
            BlockPos lower = upper ? pos.down() : pos;
            if (!upper) dropBlockAsItem(w, pos, s, 0);
            if (w.getBlockState(lower).getBlock() == this) w.setBlockState(lower, Blocks.AIR.getDefaultState(), 2);
            if (w.getBlockState(lower.up()).getBlock() == this) w.setBlockState(lower.up(), Blocks.AIR.getDefaultState(), 2);
        }
    }

    @Override
    public void onBlockPlacedBy(World w, BlockPos pos, IBlockState s, EntityLivingBase placer, ItemStack st) {
        w.setBlockState(pos.up(), getDefaultState().withProperty(HALF, ModernProps.Half.UPPER), 2);
    }

    @Override
    public void onBlockHarvested(World w, BlockPos pos, IBlockState s, EntityPlayer p) {
        if (s.getValue(HALF) == ModernProps.Half.UPPER && w.getBlockState(pos.down()).getBlock() == this) {
            if (!p.capabilities.isCreativeMode) dropBlockAsItem(w, pos.down(), w.getBlockState(pos.down()), 0);
            w.setBlockToAir(pos.down());
        }
        super.onBlockHarvested(w, pos, s, p);
    }

    @Override public Item getItemDropped(IBlockState s, Random r, int f) { return s.getValue(HALF) == ModernProps.Half.UPPER ? Items.AIR : Item.getItemFromBlock(this); }
    @Override public EnumOffsetType getOffsetType() { return EnumOffsetType.XZ; }
}

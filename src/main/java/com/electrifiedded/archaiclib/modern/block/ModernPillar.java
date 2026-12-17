package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.function.Supplier;

/** 1.20 RotatedPillarBlock (logs, wood, pillars) with optional axe stripping into another pillar. */
public class ModernPillar extends ModernBlock {
    private Supplier<net.minecraft.block.Block> stripped;
    public ModernPillar(ModernSpec s) { super(s, ModernProps.AXIS); setDefaultState(getDefaultState().withProperty(ModernProps.AXIS, EnumFacing.Axis.Y)); }
    public ModernPillar stripsTo(Supplier<net.minecraft.block.Block> b) { stripped = b; return this; }
    @Override public boolean canSustainLeaves(IBlockState s, net.minecraft.world.IBlockAccess w, BlockPos p) { return spec().material == net.minecraft.block.material.Material.WOOD; }
    @Override public boolean isWood(net.minecraft.world.IBlockAccess w, BlockPos p) { return spec().material == net.minecraft.block.material.Material.WOOD; }

    @Override
    public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing f, float hx, float hy, float hz) {
        ItemStack st = p.getHeldItem(hand);
        if (stripped == null || !(st.getItem() instanceof ItemAxe)) return super.onBlockActivated(w, pos, s, p, hand, f, hx, hy, hz);
        net.minecraft.block.Block b = stripped.get();
        w.playSound(p, pos, net.minecraft.init.SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1, 1);
        if (!w.isRemote) {
            w.setBlockState(pos, b.getDefaultState().withProperty(ModernProps.AXIS, s.getValue(ModernProps.AXIS)), 11);
            st.damageItem(1, p);
        }
        return true;
    }
}

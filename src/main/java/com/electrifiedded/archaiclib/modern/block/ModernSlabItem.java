package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Places a ModernSlab, merging into a double slab like 1.20. */
public class ModernSlabItem extends ItemBlock {
    public ModernSlabItem(ModernSlab b) { super(b); }

    @Override
    public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
        ItemStack st = p.getHeldItem(hand);
        if (!st.isEmpty() && p.canPlayerEdit(pos.offset(side), side, st)) {
            if (merge(w, pos, side == EnumFacing.UP ? ModernProps.SlabType.BOTTOM : side == EnumFacing.DOWN ? ModernProps.SlabType.TOP : null, p, st))
                return EnumActionResult.SUCCESS;
            BlockPos o = pos.offset(side);
            IBlockState there = w.getBlockState(o);
            if (there.getBlock() == block && !ModernSlab.isDouble(there) && merge(w, o, null, p, st)) return EnumActionResult.SUCCESS;
        }
        return super.onItemUse(p, w, pos, hand, side, hx, hy, hz);
    }

    private boolean merge(World w, BlockPos pos, ModernProps.SlabType need, EntityPlayer p, ItemStack st) {
        IBlockState s = w.getBlockState(pos);
        if (s.getBlock() != block || ModernSlab.isDouble(s)) return false;
        if (need != null && s.getValue(ModernSlab.TYPE) != need) return false;
        IBlockState d = s.withProperty(ModernSlab.TYPE, ModernProps.SlabType.DOUBLE);
        net.minecraft.util.math.AxisAlignedBB bb = d.getCollisionBoundingBox(w, pos);
        if (bb != null && !w.checkNoEntityCollision(bb.offset(pos))) return false;
        if (!w.setBlockState(pos, d, 11)) return false;
        net.minecraft.block.SoundType snd = block.getSoundType(d, w, pos, p);
        w.playSound(p, pos, snd.getPlaceSound(), SoundCategory.BLOCKS, (snd.getVolume() + 1) / 2f, snd.getPitch() * 0.8f);
        if (!p.capabilities.isCreativeMode) st.shrink(1);
        return true;
    }

    @Override
    public boolean canPlaceBlockOnSide(World w, BlockPos pos, EnumFacing side, EntityPlayer p, ItemStack st) {
        IBlockState s = w.getBlockState(pos);
        if (s.getBlock() == block && !ModernSlab.isDouble(s)) return true;
        IBlockState o = w.getBlockState(pos.offset(side));
        if (o.getBlock() == block && !ModernSlab.isDouble(o)) return true;
        return super.canPlaceBlockOnSide(w, pos, side, p, st);
    }
}

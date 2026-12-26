package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Places a {@link BlockKinetic} only where {@link BlockKinetic#fitsHere} allows it. */
public class ItemKinetic extends ItemBlock {
    public ItemKinetic(Block b) { super(b); }

    @Override
    public boolean placeBlockAt(ItemStack st, EntityPlayer p, World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, IBlockState s) {
        return ((BlockKinetic) block).fitsHere(w, pos, s) && super.placeBlockAt(st, p, w, pos, side, hx, hy, hz, s);
    }
}

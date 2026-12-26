/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.wrench;

import com.electrifiedded.archaiclib.modern.item.ModernItem;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityMinecart;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.items.ItemHandlerHelper;

public class WrenchItem extends ModernItem {
    public WrenchItem() { stacksTo(1); }

    @Override
    public EnumActionResult onItemUseFirst(EntityPlayer p, World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, EnumHand hand) {
        IBlockState s = w.getBlockState(pos);
        if (!(s.getBlock() instanceof IWrenchable) || !p.canPlayerEdit(pos, side, p.getHeldItem(hand))) return EnumActionResult.PASS;
        if (w.isRemote) return EnumActionResult.SUCCESS;
        if (!w.isBlockModifiable(p, pos)) return EnumActionResult.FAIL;
        IWrenchable b = (IWrenchable) s.getBlock();
        if (p.isSneaking()) { b.sneakWrenched(w, pos, s, p, side); return EnumActionResult.SUCCESS; }
        if (!b.wrenchedAt(w, pos, s, p, side, new net.minecraft.util.math.Vec3d(hx - .5, hy - .5, hz - .5))) return EnumActionResult.PASS;
        w.playSound(null, pos, SoundEvents.BLOCK_WOODEN_TRAPDOOR_CLOSE, SoundCategory.BLOCKS, .25f, 1.25f * (w.rand.nextFloat() + .5f));
        return EnumActionResult.SUCCESS;
    }

    /** the block goes into the inventory; protection mods can forbid it */
    public static void pickUp(World w, BlockPos pos, IBlockState s, EntityPlayer p) {
        if (!(p instanceof EntityPlayerMP)) return;
        EntityPlayerMP mp = (EntityPlayerMP) p;
        if (ForgeHooks.onBlockBreakEvent(w, mp.interactionManager.getGameType(), mp, pos) < 0) return;
        if (!p.isCreative()) {
            NonNullList<ItemStack> drops = NonNullList.create();
            s.getBlock().getDrops(drops, w, pos, s, 0);
            float chance = ForgeEventFactory.fireBlockHarvesting(drops, w, pos, s, 0, 1, false, p);
            for (ItemStack d : drops) if (w.rand.nextFloat() <= chance) ItemHandlerHelper.giveItemToPlayer(p, d);
        }
        w.destroyBlock(pos, false);
        w.playSound(null, pos, SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.BLOCKS, .25f, .75f * (w.rand.nextFloat() * .5f + .5f));
    }

    /** a casing comes off */
    public static void breakEffect(World w, BlockPos pos, IBlockState s) { w.playEvent(2001, pos, Block.getStateId(s)); }

    /** one hit takes a minecart apart */
    @Override
    public boolean onLeftClickEntity(ItemStack st, EntityPlayer p, Entity e) {
        if (!(e instanceof EntityMinecart) || p.isCreative()) return false;
        if (!p.world.isRemote) e.attackEntityFrom(DamageSource.causePlayerDamage(p), 100);
        return true;
    }
}

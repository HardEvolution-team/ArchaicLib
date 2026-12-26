/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.recipe;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.List;

/** "Use" an item on a block to make another block: first input = the block, second = the item, first result = the new block. */
public final class ItemApplication {
    /** someone has made a block this way */
    public static final java.util.List<java.util.function.BiConsumer<EntityPlayer, Block>> MADE = new java.util.ArrayList<>();
    private final ModernRecipes recipes;
    private final String type;

    private ItemApplication(ModernRecipes r, String t) { recipes = r; type = t; }

    public static void install(ModernRecipes r, String type) { MinecraftForge.EVENT_BUS.register(new ItemApplication(r, type)); }

    @SubscribeEvent
    public void use(PlayerInteractEvent.RightClickBlock e) {
        ItemStack held = e.getItemStack();
        World w = e.getWorld();
        BlockPos pos = e.getPos();
        EntityPlayer p = e.getEntityPlayer();
        if (held.isEmpty() || p.isSpectator()) return;
        IBlockState s = w.getBlockState(pos);
        ItemStack block = new ItemStack(s.getBlock(), 1, s.getBlock().damageDropped(s));
        for (ModernRecipes.Processing q : recipes.all(type)) if (q.takes(block) && q.inputs.size() > 1 && q.inputs.get(1).apply(held)) { apply(e, w, pos, s, p, held, q); return; }
    }

    @SuppressWarnings("deprecation")
    private static void apply(PlayerInteractEvent.RightClickBlock e, World w, BlockPos pos, IBlockState from, EntityPlayer p, ItemStack held, ModernRecipes.Processing r) {
        ItemStack first = r.results.get(0).stack;
        if (!(first.getItem() instanceof ItemBlock) || !p.canPlayerEdit(pos, e.getFace() == null ? EnumFacing.UP : e.getFace(), held) || !w.isBlockModifiable(p, pos)) return;
        e.setCancellationResult(EnumActionResult.SUCCESS);
        e.setCanceled(true);
        if (w.isRemote) return;
        w.playEvent(2001, pos, Block.getStateId(from));
        w.playSound(null, pos, SoundEvents.BLOCK_METAL_BREAK, SoundCategory.PLAYERS, 1, 1.45f);
        w.setBlockState(pos, ((ItemBlock) first.getItem()).getBlock().getStateFromMeta(first.getItem().getMetadata(first.getMetadata())), 3);
        for (java.util.function.BiConsumer<EntityPlayer, Block> b : MADE) b.accept(p, ((ItemBlock) first.getItem()).getBlock());
        List<ModernRecipes.Output> more = r.results.subList(1, r.results.size());
        for (ModernRecipes.Output o : more) { ItemStack s = o.roll(w.rand); if (!s.isEmpty()) Block.spawnAsEntity(w, pos, s); }
        if (p.capabilities.isCreativeMode) return;
        if (held.isItemStackDamageable()) { held.damageItem(1, p); return; }
        ItemStack rest = ForgeHooks.getContainerItem(held);
        held.shrink(1);
        if (rest.isEmpty()) return;
        if (held.isEmpty()) p.setHeldItem(e.getHand(), rest);
        else ItemHandlerHelper.giveItemToPlayer(p, rest);
    }
}

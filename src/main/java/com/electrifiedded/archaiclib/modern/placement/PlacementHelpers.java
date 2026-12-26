/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.placement;

import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Predicate;

/**
 * "Use" with a fitting block on a placed one puts it where it belongs (the next shaft of a line, the meshing cogwheel),
 * with a preview. Sneaking places as usual.
 */
public final class PlacementHelpers {
    private PlacementHelpers() {}

    public static final class Spot {
        public final BlockPos pos;
        public final IBlockState state;
        public Spot(BlockPos pos, IBlockState state) { this.pos = pos; this.state = state; }
    }

    public interface Rule {
        /** @param hit relative to the centre of the block; null = place as usual */
        @Nullable Spot find(World w, BlockPos pos, IBlockState on, Block held, EnumFacing side, Vec3d hit);
    }

    private static final class Entry {
        final Predicate<Block> held; final Predicate<IBlockState> on; final Rule rule;
        Entry(Predicate<Block> held, Predicate<IBlockState> on, Rule rule) { this.held = held; this.on = on; this.rule = rule; }
    }
    private static final List<Entry> ALL = new ArrayList<>();

    /** first matching rule wins */
    public static synchronized void add(Predicate<Block> held, Predicate<IBlockState> on, Rule rule) {
        if (ALL.isEmpty()) {
            MinecraftForge.EVENT_BUS.register(PlacementHelpers.class);
            if (FMLCommonHandler.instance().getSide() == Side.CLIENT) com.electrifiedded.archaiclib.modern.placement.client.PlacementGhost.install();
        }
        ALL.add(new Entry(held, on, rule));
    }

    /** sides from the nearest to the hit to the farthest, without the given axes */
    public static List<EnumFacing> nearest(Vec3d hit, EnumFacing.Axis... not) {
        List<EnumFacing> l = new ArrayList<>(6);
        List<EnumFacing.Axis> n = Arrays.asList(not);
        for (EnumFacing f : EnumFacing.VALUES) if (!n.contains(f.getAxis())) l.add(f);
        l.sort(Comparator.comparingDouble(f -> -(hit.x * f.getXOffset() + hit.y * f.getYOffset() + hit.z * f.getZOffset())));
        return l;
    }

    public static boolean free(World w, BlockPos p) { return !w.isOutsideBuildHeight(p) && w.isBlockLoaded(p) && w.getBlockState(p).getBlock().isReplaceable(w, p); }

    @Nullable
    public static Spot find(EntityPlayer p, ItemStack st, BlockPos pos, EnumFacing side, Vec3d hitVec) {
        if (p == null || p.isSneaking() || p.isSpectator() || !p.capabilities.allowEdit || !(st.getItem() instanceof ItemBlock)) return null;
        Block held = ((ItemBlock) st.getItem()).getBlock();
        IBlockState on = p.world.getBlockState(pos);
        for (Entry e : ALL) {
            if (!e.held.test(held) || !e.on.test(on)) continue;
            Spot s = e.rule.find(p.world, pos, on, held, side, hitVec.subtract(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5));
            return s != null && free(p.world, s.pos) ? s : null;
        }
        return null;
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (e.getFace() == null || e.getHitVec() == null) return;
        Spot s = find(e.getEntityPlayer(), e.getItemStack(), e.getPos(), e.getFace(), e.getHitVec());
        if (s == null || !place(e.getEntityPlayer(), e.getHand(), e.getItemStack(), s, e.getFace())) return;
        e.setCanceled(true);
        e.setCancellationResult(EnumActionResult.SUCCESS);
    }

    private static boolean place(EntityPlayer p, EnumHand hand, ItemStack st, Spot s, EnumFacing side) {
        World w = p.world;
        if (!w.isBlockModifiable(p, s.pos) || !p.canPlayerEdit(s.pos, side, st) || !w.mayPlace(s.state.getBlock(), s.pos, false, side, p)) return false;
        if (!w.isRemote) {
            BlockSnapshot before = BlockSnapshot.getBlockSnapshot(w, s.pos);
            if (!w.setBlockState(s.pos, s.state, 11)) return false;
            if (ForgeEventFactory.onPlayerBlockPlace(p, before, side, hand).isCanceled()) {
                before.restore(true, false);
                // the client is not told about the refusal otherwise
                p.inventoryContainer.detectAndSendChanges();
                return true;
            }
            IBlockState now = w.getBlockState(s.pos);
            if (now.getBlock() == s.state.getBlock()) now.getBlock().onBlockPlacedBy(w, s.pos, now, p, st);
            if (p instanceof EntityPlayerMP) CriteriaTriggers.PLACED_BLOCK.trigger((EntityPlayerMP) p, s.pos, st);
        }
        SoundType t = s.state.getBlock().getSoundType(s.state, w, s.pos, p);
        w.playSound(p, s.pos, t.getPlaceSound(), SoundCategory.BLOCKS, (t.getVolume() + 1) / 2, t.getPitch() * .8f);
        if (!p.isCreative()) st.shrink(1);
        return true;
    }
}

/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.*;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Breaking blocks with a machine: one block, or what falls with it (a tree, cactus, sugar cane, chorus plant). */
public final class BlockCutter {
    private BlockCutter() {}
    private static final int MOST = 8192, LEAF_REACH = 6;

    /** @param effect chance of particles and sound */
    public static void destroy(World w, BlockPos p, float effect, Consumer<ItemStack> drops) {
        IBlockState s = w.getBlockState(p);
        Block b = s.getBlock();
        if (b.isAir(s, w, p)) return;
        // such blocks drop their contents themselves
        if (b.hasTileEntity(s)) { w.destroyBlock(p, true); return; }
        if (w.rand.nextFloat() < effect) w.playEvent(2001, p, Block.getStateId(s));
        NonNullList<ItemStack> l = NonNullList.create();
        float chance = 1;
        if (w.getGameRules().getBoolean("doTileDrops") && !w.restoringBlockSnapshots) {
            b.getDrops(l, w, p, s, 0);
            chance = ForgeEventFactory.fireBlockHarvesting(l, w, p, s, 0, 1, false, null);
        }
        w.setBlockState(p, Blocks.AIR.getDefaultState(), 3);
        for (ItemStack i : l) if (!i.isEmpty() && w.rand.nextFloat() <= chance) drops.accept(i);
    }

    public static EntityItem drop(World w, double x, double y, double z, ItemStack s, double vx, double vy, double vz) {
        EntityItem e = new EntityItem(w, x, y, z, s);
        e.setDefaultPickupDelay();
        e.motionX = vx;
        e.motionY = vy;
        e.motionZ = vz;
        w.spawnEntity(e);
        return e;
    }

    public static boolean breakable(IBlockState s, float hardness) { return !s.getMaterial().isLiquid() && s.getMaterial() != Material.AIR && hardness >= 0; }

    private static boolean mushroom(IBlockState s) { return s.getBlock() instanceof BlockHugeMushroom; }
    private static boolean stem(IBlockState s) { BlockHugeMushroom.EnumType t = s.getValue(BlockHugeMushroom.VARIANT); return t == BlockHugeMushroom.EnumType.STEM || t == BlockHugeMushroom.EnumType.ALL_STEM; }
    public static boolean isLog(World w, BlockPos p, IBlockState s) { return mushroom(s) ? stem(s) : s.getBlock() instanceof BlockLog || s.getBlock().isWood(w, p); }
    private static boolean isLeaf(World w, BlockPos p, IBlockState s) {
        if (mushroom(s)) return !stem(s);
        // put there by a player
        if (s.getBlock() instanceof BlockLeaves && s.getPropertyKeys().contains(BlockLeaves.DECAYABLE) && !s.getValue(BlockLeaves.DECAYABLE)) return false;
        return s.getBlock().isLeaves(s, w, p);
    }
    private static boolean plant(Block b) { return b instanceof BlockCactus || b instanceof BlockReed; }
    private static boolean chorus(Block b) { return b instanceof BlockChorusPlant || b instanceof BlockChorusFlower; }

    /** what a saw cuts */
    public static boolean sawable(World w, BlockPos p, IBlockState s) {
        Block b = s.getBlock();
        return mushroom(s) || isLog(w, p, s) || b.isLeaves(s, w, p) || plant(b) || chorus(b) || b instanceof BlockMelon || b instanceof BlockPumpkin;
    }

    /** Call after the block at {@code pos}, which was {@code cut}, is gone. */
    public static void fell(World w, BlockPos pos, IBlockState cut, BiConsumer<BlockPos, ItemStack> drops) {
        Block b = cut.getBlock();
        if (plant(b)) {
            BlockPos top = pos;
            while (w.getBlockState(top.up()).getBlock() == b) top = top.up();
            for (; !top.equals(pos); top = top.down()) take(w, top, .5f, drops);
        } else if (chorus(b)) {
            List<BlockPos> l = flood(w, Collections.singletonList(pos), EnumFacing.VALUES);
            for (int i = l.size() - 1; i >= 0; i--) take(w, l.get(i), .5f, drops);
        } else if (isLog(w, pos, cut) && loose(w, pos)) tree(w, pos, drops);
    }

    private static void take(World w, BlockPos p, float effect, BiConsumer<BlockPos, ItemStack> drops) { destroy(w, p, effect, s -> drops.accept(p, s)); }

    /** chorus blocks connected with the start, the farthest last */
    private static List<BlockPos> flood(World w, List<BlockPos> from, EnumFacing[] sides) {
        Set<BlockPos> seen = new LinkedHashSet<>();
        Deque<BlockPos> q = new ArrayDeque<>(from);
        while (!q.isEmpty() && seen.size() < MOST) {
            BlockPos p = q.poll();
            for (EnumFacing f : sides) { BlockPos n = p.offset(f); if (w.isBlockLoaded(n) && chorus(w.getBlockState(n).getBlock()) && seen.add(n)) q.add(n); }
        }
        return new ArrayList<>(seen);
    }

    private static boolean log(World w, BlockPos p) { return w.isBlockLoaded(p) && isLog(w, p, w.getBlockState(p)); }

    /** nothing in the two layers from the cut on stands on another log */
    private static boolean loose(World w, BlockPos cut) {
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> q = new ArrayDeque<>(Arrays.asList(cut, cut.up()));
        while (!q.isEmpty() && seen.size() < MOST) {
            BlockPos p = q.poll();
            if (!seen.add(p) || !log(w, p)) continue;
            boolean low = p.getY() == cut.getY();
            if (!low && !cut.equals(p.down()) && log(w, p.down())) return false;
            for (EnumFacing f : EnumFacing.VALUES) if (f != EnumFacing.DOWN && (f != EnumFacing.UP || low)) q.add(p.offset(f));
        }
        return true;
    }

    private static void tree(World w, BlockPos cut, BiConsumer<BlockPos, ItemStack> drops) {
        Set<BlockPos> logs = new LinkedHashSet<>();
        Deque<BlockPos> q = new ArrayDeque<>();
        q.add(cut);
        while (!q.isEmpty() && logs.size() < MOST) {
            BlockPos p = q.poll();
            // branches lean: also the corners
            for (int y = 0; y <= 1; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                BlockPos n = p.add(x, y, z);
                if (log(w, n) && logs.add(n)) q.add(n);
            }
        }
        // a leaf goes with the log it is nearest to
        Set<BlockPos> foreign = new LinkedHashSet<>();
        Map<BlockPos, Integer> own = leaves(w, logs, logs, foreign), other = foreign.isEmpty() ? Collections.emptyMap() : leaves(w, foreign, logs, null);
        List<BlockPos> l = new ArrayList<>(logs);
        for (int i = l.size() - 1; i >= 0; i--) take(w, l.get(i), .5f, drops);
        own.forEach((p, d) -> { if (other.getOrDefault(p, Integer.MAX_VALUE) > d) take(w, p, .125f, drops); });
    }

    /** leaves around logs with their distance; {@code foreign} gets the logs met that are not in {@code cut} */
    private static Map<BlockPos, Integer> leaves(World w, Set<BlockPos> from, Set<BlockPos> cut, Set<BlockPos> foreign) {
        Map<BlockPos, Integer> out = new LinkedHashMap<>();
        Deque<BlockPos> q = new ArrayDeque<>(from);
        while (!q.isEmpty() && out.size() < MOST) {
            BlockPos p = q.poll();
            int d = out.getOrDefault(p, 0) + 1;
            for (EnumFacing f : EnumFacing.VALUES) {
                BlockPos n = p.offset(f);
                if (out.containsKey(n) || !w.isBlockLoaded(n)) continue;
                IBlockState s = w.getBlockState(n);
                if (isLeaf(w, n, s)) { if (d <= LEAF_REACH) { out.put(n, d); q.add(n); } }
                else if (foreign != null && out.containsKey(p) && !cut.contains(n) && isLog(w, n, s)) foreign.add(n);
            }
        }
        return out;
    }
}

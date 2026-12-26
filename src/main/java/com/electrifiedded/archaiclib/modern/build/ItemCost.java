/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.build;

import net.minecraft.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.*;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.IFluidBlock;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** Which items it takes to place a block or an entity. */
public final class ItemCost {
    private ItemCost() {}
    /** for blocks that need something else than their item; return null for the usual */
    public static final List<Function<IBlockState, List<ItemStack>>> RULES = new ArrayList<>();
    /** what the settings of a block need on top of it, from the saved data of its tile */
    public static final List<BiConsumer<NBTTagCompound, List<Need>>> EXTRAS = new ArrayList<>();
    /** by saved data; null = not known */
    public static final List<Function<NBTTagCompound, List<Need>>> ENTITIES = new ArrayList<>();

    public static final class Need {
        public final ItemStack stack;
        /** loses a point of durability only */
        public final boolean wears;
        /** the data of the item has to be the same */
        public final boolean exact;
        public Need(ItemStack s, boolean wears, boolean exact) { stack = s; this.wears = wears; this.exact = exact; }
        public static Need of(ItemStack s) { return new Need(s, false, false); }
        public static Need exact(ItemStack s) { return new Need(s, false, true); }
        public boolean fits(ItemStack s) { return wears ? s.getItem() == stack.getItem() : like(stack, s) && (!exact || ItemStack.areItemStackTagsEqual(stack, s)); }
    }

    /** null = cannot be placed by hand, empty = nothing (such as the upper half of a door) */
    @Nullable
    public static List<ItemStack> of(World w, BlockPos p, IBlockState s) {
        Block b = s.getBlock();
        for (Function<IBlockState, List<ItemStack>> f : RULES) { List<ItemStack> l = f.apply(s); if (l != null) return l; }
        if (b == Blocks.AIR) return Collections.emptyList();
        if (b instanceof BlockLiquid || b instanceof IFluidBlock) return null;
        if (isSecondHalf(s) || b instanceof BlockPistonExtension || b instanceof BlockPistonMoving) return Collections.emptyList();
        if (b instanceof BlockFarmland || b instanceof BlockGrassPath) return Collections.singletonList(new ItemStack(Blocks.DIRT));
        ItemStack i;
        try { i = b.getItem(w, p, s); } catch (RuntimeException e) { i = new ItemStack(Item.getItemFromBlock(b), 1, b.damageDropped(s)); }
        if (b instanceof BlockFlowerPot) return i.getItem() == Items.FLOWER_POT ? Collections.singletonList(i) : Arrays.asList(new ItemStack(Items.FLOWER_POT), i);
        // a block without an item of its own: what it leaves
        if (i.isEmpty()) i = new ItemStack(b.getItemDropped(s, new java.util.Random(), 0), 1, b.damageDropped(s));
        if (i.isEmpty()) return null;
        if (b instanceof BlockSlab && ((BlockSlab) b).isDouble()) i.setCount(2);
        if (b instanceof BlockSnow) i = new ItemStack(Blocks.SNOW_LAYER, s.getValue(BlockSnow.LAYERS));
        return Collections.singletonList(i);
    }
    /** with the settings of its tile */
    @Nullable
    public static List<Need> needs(World w, BlockPos p, IBlockState s, @Nullable NBTTagCompound tile) {
        List<ItemStack> l = of(w, p, s);
        if (l == null) return null;
        List<Need> r = new ArrayList<>();
        for (ItemStack i : l) if (!i.isEmpty()) r.add(Need.of(i));
        if (tile != null) for (BiConsumer<NBTTagCompound, List<Need>> e : EXTRAS) e.accept(tile, r);
        return r;
    }
    @Nullable
    public static List<Need> ofEntity(NBTTagCompound t) {
        for (Function<NBTTagCompound, List<Need>> f : ENTITIES) { List<Need> l = f.apply(t); if (l != null) return l; }
        List<Need> l = new ArrayList<>();
        switch (t.getString("id")) {
            case "minecraft:painting": l.add(Need.of(new ItemStack(Items.PAINTING))); return l;
            case "minecraft:item_frame": {
                l.add(Need.of(new ItemStack(Items.ITEM_FRAME)));
                ItemStack i = new ItemStack(t.getCompoundTag("Item"));
                if (!i.isEmpty()) l.add(Need.exact(i));
                return l;
            }
            case "minecraft:armor_stand": {
                l.add(Need.of(new ItemStack(Items.ARMOR_STAND)));
                for (String k : new String[]{"HandItems", "ArmorItems"}) for (NBTBase b : t.getTagList(k, 10)) { ItemStack i = new ItemStack((NBTTagCompound) b); if (!i.isEmpty()) l.add(Need.exact(i)); }
                return l;
            }
            default: return null;
        }
    }

    /** placed together with the other half */
    public static boolean isSecondHalf(IBlockState s) {
        Block b = s.getBlock();
        return b instanceof BlockDoor && s.getValue(BlockDoor.HALF) == BlockDoor.EnumDoorHalf.UPPER || b instanceof BlockBed && s.getValue(BlockBed.PART) == BlockBed.EnumPartType.HEAD
                || b instanceof BlockDoublePlant && s.getValue(BlockDoublePlant.HALF) == BlockDoublePlant.EnumBlockHalf.UPPER;
    }
    /** where the second half of this first one is, relative; null = there is none */
    @Nullable
    public static BlockPos secondHalf(IBlockState s) {
        if (isSecondHalf(s)) return null;
        Block b = s.getBlock();
        return b instanceof BlockDoor || b instanceof BlockDoublePlant ? BlockPos.ORIGIN.up() : b instanceof BlockBed ? BlockPos.ORIGIN.offset(s.getValue(BlockBed.FACING)) : null;
    }
    public static boolean like(ItemStack need, ItemStack s) { return !s.isEmpty() && s.getItem() == need.getItem() && (!need.getHasSubtypes() || s.getMetadata() == need.getMetadata()); }

    /** takes all of it from the player, or nothing */
    public static boolean pay(EntityPlayer p, @Nullable List<ItemStack> cost) {
        if (cost == null) return false;
        if (p.isCreative()) return true;
        for (int go = 0; go < 2; go++) for (ItemStack c : cost) {
            int left = c.getCount();
            for (int i = 0; i < p.inventory.getSizeInventory() && left > 0; i++) {
                ItemStack s = p.inventory.getStackInSlot(i);
                if (!like(c, s)) continue;
                int n = Math.min(left, s.getCount());
                left -= n;
                if (go == 1) p.inventory.decrStackSize(i, n);
            }
            if (left > 0) return false;
        }
        return true;
    }
}

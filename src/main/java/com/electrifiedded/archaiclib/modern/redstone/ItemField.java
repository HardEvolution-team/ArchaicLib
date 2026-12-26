/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.redstone;

import com.electrifiedded.archaiclib.modern.filter.FilterSlot;
import com.electrifiedded.archaiclib.modern.value.IValueBox;
import com.electrifiedded.archaiclib.modern.wrench.WrenchItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.function.*;

/** A field that shows an item as a sign (a frequency); the item itself stays with the player. */
public class ItemField implements IValueBox {
    /** "use" with these does not set the field */
    public static final java.util.Set<net.minecraft.item.Item> IGNORED = new java.util.HashSet<>();
    private final String title;
    private final Function<EnumFacing, Vec3d> spot;
    private final Consumer<ItemStack> set;
    private ItemStack stack = ItemStack.EMPTY;

    /** @param set server: gets the new item and has to call {@link #put} */
    public ItemField(String title, Function<EnumFacing, Vec3d> spot, Consumer<ItemStack> set) { this.title = title; this.spot = spot; this.set = set; }
    public ItemStack stack() { return stack; }
    public void put(ItemStack s) { stack = s; }

    @Override
    public void valueTapped(EntityPlayer p, EnumHand hand) {
        ItemStack in = p.getHeldItem(hand);
        in = in.isEmpty() ? ItemStack.EMPTY : ItemHandlerHelper.copyStackWithSize(in, 1);
        if (ItemStack.areItemStacksEqual(in, stack)) return;
        set.accept(in);
        p.world.playSound(null, p.getPosition(), SoundEvents.ENTITY_ITEMFRAME_ADD_ITEM, SoundCategory.BLOCKS, .25f, .1f);
    }

    @Override public net.minecraft.nbt.NBTTagCompound valueCopy() { net.minecraft.nbt.NBTTagCompound t = new net.minecraft.nbt.NBTTagCompound(); t.setTag("Item", stack.writeToNBT(new net.minecraft.nbt.NBTTagCompound())); return t; }
    @Override public boolean valuePaste(EntityPlayer p, net.minecraft.nbt.NBTTagCompound t, boolean simulate) { if (!t.hasKey("Item")) return false; if (!simulate) set.accept(new ItemStack(t.getCompoundTag("Item"))); return true; }

    @Override public String valueTitle() { return title; }
    @Nullable @Override public String valueHint() { return FilterSlot.prefix + (stack.isEmpty() ? "filter.click_to_set" : "filter.click_to_replace"); }
    @Override public boolean valueTakes(ItemStack held) { return !(held.getItem() instanceof WrenchItem) && !IGNORED.contains(held.getItem()); }
    @Override public boolean valueSlides() { return false; }
    @Override public int valueColumns() { return 0; }
    @Override public String[] valueRows() { return new String[]{""}; }
    @Override public int valueRow() { return 0; }
    @Override public int valueColumn() { return 0; }
    @Override public void applyValue(int row, int column) {}
    @Override public String valueText(int row, int column) { return ""; }
    @Override public String valueShort() { return ""; }
    @Override public ItemStack valueItem() { return stack; }
    @Nullable @Override public Vec3d valueSpot(EnumFacing side) { return spot.apply(side); }
}

/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.world.World;
import net.minecraft.inventory.InventoryHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.items.*;

import javax.annotation.Nonnull;
import java.util.*;

/** One stack that is being worked on, then what came of it (saw, crushing wheels). Takes the next one once it is empty. */
public final class WorkPiece implements IItemHandler {
    private final Runnable changed, started;
    private final int most;
    public ItemStack in = ItemStack.EMPTY;
    public final List<ItemStack> out = new ArrayList<>();
    /** ticks at unit speed */
    public float left, whole;
    public boolean done;

    /** @param most items at once; @param started a new stack is in */
    public WorkPiece(int most, Runnable changed, Runnable started) { this.most = most; this.changed = changed; this.started = started; }

    public boolean isEmpty() { return in.isEmpty() && out.isEmpty(); }
    public List<ItemStack> all() { List<ItemStack> l = new ArrayList<>(out); if (!in.isEmpty()) l.add(0, in); return l; }
    public void clear() { in = ItemStack.EMPTY; out.clear(); left = whole = 0; done = false; }
    public void time(float t) { left = whole = t; done = false; }
    /** the results take the place of the stack */
    public void finish(List<ItemStack> results) { in = ItemStack.EMPTY; out.clear(); out.addAll(results); done = true; }
    public void put(ItemStack s) { clear(); in = s; started.run(); changed.run(); }

    public void drop(World w, BlockPos p) { for (ItemStack s : all()) InventoryHelper.spawnItemStack(w, p.getX(), p.getY(), p.getZ(), s); clear(); }

    @Override public int getSlots() { return 1 + out.size(); }
    @Override public int getSlotLimit(int slot) { return most; }
    @Nonnull @Override public ItemStack getStackInSlot(int slot) { return slot == 0 ? in : slot <= out.size() ? out.get(slot - 1) : ItemStack.EMPTY; }
    @Nonnull
    @Override
    public ItemStack insertItem(int slot, @Nonnull ItemStack s, boolean simulate) {
        if (slot != 0 || s.isEmpty() || !isEmpty()) return s;
        int n = Math.min(Math.min(s.getCount(), most), s.getMaxStackSize());
        if (!simulate) put(ItemHandlerHelper.copyStackWithSize(s, n));
        return ItemHandlerHelper.copyStackWithSize(s, s.getCount() - n);
    }
    @Nonnull
    @Override
    public ItemStack extractItem(int slot, int n, boolean simulate) { return ItemStack.EMPTY; }

    public NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setTag("In", in.writeToNBT(new NBTTagCompound()));
        NBTTagList l = new NBTTagList();
        for (ItemStack s : out) l.appendTag(s.writeToNBT(new NBTTagCompound()));
        t.setTag("Out", l);
        t.setFloat("ProcessingTime", left);
        t.setFloat("RecipeTime", whole);
        t.setBoolean("AppliedRecipe", done);
        return t;
    }
    public void read(NBTTagCompound t) {
        in = new ItemStack(t.getCompoundTag("In"));
        out.clear();
        for (NBTBase b : t.getTagList("Out", 10)) { ItemStack s = new ItemStack((NBTTagCompound) b); if (!s.isEmpty()) out.add(s); }
        left = t.getFloat("ProcessingTime");
        whole = t.getFloat("RecipeTime");
        done = t.getBoolean("AppliedRecipe");
    }
}

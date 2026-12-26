/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.filter;

import net.minecraft.entity.player.*;
import net.minecraft.init.Items;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.EnumHand;
import net.minecraftforge.items.*;

import javax.annotation.Nonnull;
import java.util.*;

/** The items in it are pictures: nothing is taken from the player. Written into the filter when it is closed. */
public final class FilterMenu extends Container {
    /** buttons; from ADD on: number of the attribute * 2, + 1 = inverted */
    public static final int CLEAR = 0, DENY = 1, ALLOW = 2, RESPECT = 3, IGNORE = 4, ANY = 5, ALL = 6, NONE = 7, ADD = 8, MOST = (127 - ADD) / 2;

    public final boolean attributes;
    /** place of the player's items */
    public final int left, top;
    public final ItemStackHandler shown;
    public boolean deny, respect;
    public int mode;
    public final List<ItemAttributes.Entry> chosen;

    private final EntityPlayer player;
    private final EnumHand hand;
    private final net.minecraft.item.Item kind;
    private final int heldSlot;

    FilterMenu(EntityPlayer p, EnumHand hand) {
        player = p;
        this.hand = hand;
        ItemStack f = p.getHeldItem(hand);
        kind = f.getItem();
        attributes = ((ItemFilter) kind).attributes;
        heldSlot = hand == EnumHand.MAIN_HAND ? p.inventory.currentItem : -1;
        left = attributes ? 51 : 38;
        top = attributes ? 107 : 121;
        for (int y = 0; y < 3; y++) for (int x = 0; x < 9; x++) addSlotToContainer(new Slot(p.inventory, x + y * 9 + 9, left + x * 18, top + y * 18));
        for (int x = 0; x < 9; x++) {
            boolean lock = x == heldSlot;
            addSlotToContainer(new Slot(p.inventory, x, left + x * 18, top + 58) {
                @Override public boolean canTakeStack(EntityPlayer q) { return !lock; }
                @Override public boolean isItemValid(ItemStack s) { return !lock; }
            });
        }
        deny = ItemFilter.flag(f, "Blacklist");
        respect = ItemFilter.flag(f, "RespectNBT");
        mode = ItemFilter.mode(f);
        chosen = ItemFilter.entries(f);
        shown = new ItemStackHandler(attributes ? 2 : ItemFilter.SIZE);
        if (attributes) {
            shown.setStackInSlot(1, new ItemStack(Items.NAME_TAG));
            addSlotToContainer(new Ghost(0, 16, 27));
            addSlotToContainer(new Ghost(1, 16, 62));
        } else {
            List<ItemStack> l = ItemFilter.items(f);
            for (int i = 0; i < l.size(); i++) shown.setStackInSlot(i, l.get(i));
            for (int i = 0; i < ItemFilter.SIZE; i++) addSlotToContainer(new Ghost(i, 23 + i % 9 * 18, 25 + i / 9 * 18));
        }
    }

    private final class Ghost extends SlotItemHandler {
        Ghost(int i, int x, int y) { super(shown, i, x, y); }
        @Override public boolean canTakeStack(EntityPlayer p) { return false; }
        @Override public boolean isItemValid(@Nonnull ItemStack s) { return false; }
    }

    @Override public boolean canDragIntoSlot(Slot s) { return !(s instanceof Ghost) && s.slotNumber != lockedSlot(); }
    @Override public boolean canMergeSlot(ItemStack s, Slot slot) { return !(slot instanceof Ghost) && slot.slotNumber != lockedSlot(); }
    private int lockedSlot() { return heldSlot < 0 ? -1 : 27 + heldSlot; }

    /** the attributes of the item on show; the same list on both sides */
    public List<ItemAttributes.Entry> offered() {
        List<ItemAttributes.Entry> l = attributes ? ItemAttributes.of(shown.getStackInSlot(0)) : new ArrayList<>();
        return l.size() > MOST ? l.subList(0, MOST) : l;
    }
    public boolean has(ItemAttributes.Entry e) { for (ItemAttributes.Entry c : chosen) if (c.about(e)) return true; return false; }

    /** both sides */
    @Override
    public boolean enchantItem(EntityPlayer p, int b) {
        if (b >= ADD) {
            List<ItemAttributes.Entry> l = offered();
            int i = (b - ADD) / 2;
            if (i >= l.size() || has(l.get(i))) return false;
            chosen.add(new ItemAttributes.Entry(l.get(i).kind, l.get(i).value, (b - ADD) % 2 == 1));
            return true;
        }
        switch (b) {
            case CLEAR:
                if (attributes) chosen.clear();
                else for (int i = 0; i < shown.getSlots(); i++) shown.setStackInSlot(i, ItemStack.EMPTY);
                return true;
            case DENY: case ALLOW: deny = b == DENY; return true;
            case RESPECT: case IGNORE: respect = b == RESPECT; return true;
            case ANY: case ALL: case NONE: mode = b - ANY; return true;
            default: return false;
        }
    }

    private void show(int i, ItemStack s) { if (!attributes || i == 0) shown.setStackInSlot(i, s.isEmpty() ? ItemStack.EMPTY : ItemHandlerHelper.copyStackWithSize(s, 1)); }

    @Override
    public ItemStack slotClick(int id, int button, ClickType type, EntityPlayer p) {
        if (type == ClickType.SWAP && button == heldSlot || id >= 0 && id == lockedSlot()) return ItemStack.EMPTY;
        if (id < 36 || id >= inventorySlots.size()) return super.slotClick(id, button, type, p);
        if (type == ClickType.PICKUP) show(id - 36, p.inventory.getItemStack());
        else if (type == ClickType.QUICK_MOVE) show(id - 36, ItemStack.EMPTY);
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer p, int id) {
        ItemStack s = id < 36 ? inventorySlots.get(id).getStack() : ItemStack.EMPTY;
        if (s.isEmpty()) return ItemStack.EMPTY;
        if (attributes) { show(0, s); return ItemStack.EMPTY; }
        int free = -1;
        for (int i = shown.getSlots() - 1; i >= 0; i--) {
            if (shown.getStackInSlot(i).isEmpty()) free = i;
            else if (ItemHandlerHelper.canItemStacksStack(shown.getStackInSlot(i), s)) return ItemStack.EMPTY;
        }
        if (free >= 0) show(free, s);
        return ItemStack.EMPTY;
    }

    @Override public boolean canInteractWith(EntityPlayer p) { return p.getHeldItem(hand).getItem() == kind; }

    @Override
    public void onContainerClosed(EntityPlayer p) {
        super.onContainerClosed(p);
        ItemStack f = p.getHeldItem(hand);
        if (p.world.isRemote || f.getItem() != kind) return;
        NBTTagCompound t = f.hasTagCompound() ? f.getTagCompound() : new NBTTagCompound();
        NBTTagList l = new NBTTagList();
        if (attributes) {
            for (ItemAttributes.Entry e : chosen) l.appendTag(e.write());
            put(t, "Attributes", l);
            if (mode == 0) t.removeTag("Mode"); else t.setByte("Mode", (byte) mode);
        } else {
            for (int i = 0; i < shown.getSlots(); i++) {
                if (shown.getStackInSlot(i).isEmpty()) continue;
                NBTTagCompound s = shown.getStackInSlot(i).writeToNBT(new NBTTagCompound());
                s.setByte("Slot", (byte) i);
                l.appendTag(s);
            }
            put(t, "Items", l);
            flag(t, "Blacklist", deny);
            flag(t, "RespectNBT", respect);
        }
        // an untouched filter stacks with new ones
        f.setTagCompound(t.isEmpty() ? null : t);
    }
    private static void put(NBTTagCompound t, String k, NBTTagList l) { if (l.isEmpty()) t.removeTag(k); else t.setTag(k, l); }
    private static void flag(NBTTagCompound t, String k, boolean on) { if (on) t.setBoolean(k, true); else t.removeTag(k); }
}

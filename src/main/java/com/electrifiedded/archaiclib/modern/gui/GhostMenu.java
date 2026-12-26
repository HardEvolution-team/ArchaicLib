/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.gui;

import net.minecraft.entity.player.*;
import net.minecraft.inventory.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumHand;
import net.minecraftforge.items.*;

import javax.annotation.*;

/**
 * Container with the player's items (slots 0..35) and pictures of items: a click on a picture copies what the player holds.
 * {@link #data} goes from the screen to {@link #message} on the server.
 */
public abstract class GhostMenu extends Container {
    public static final int FIRST = 36;
    public final EntityPlayer player;
    /** the hand whose item is edited; its slot is locked. Null = something else is */
    @Nullable public final EnumHand hand;
    @Nullable private final net.minecraft.item.Item kind;
    private final int locked;

    /** x, y: the first slot of the player's items */
    protected GhostMenu(EntityPlayer p, @Nullable EnumHand hand, int x, int y) {
        player = p;
        this.hand = hand;
        kind = hand == null ? null : p.getHeldItem(hand).getItem();
        locked = hand == EnumHand.MAIN_HAND ? 27 + p.inventory.currentItem : -1;
        for (int j = 0; j < 3; j++) for (int i = 0; i < 9; i++) addSlotToContainer(new Slot(p.inventory, i + j * 9 + 9, x + i * 18, y + j * 18));
        for (int i = 0; i < 9; i++) {
            boolean lock = 27 + i == locked;
            addSlotToContainer(new Slot(p.inventory, i, x + i * 18, y + 58) {
                @Override public boolean canTakeStack(EntityPlayer q) { return !lock; }
                @Override public boolean isItemValid(ItemStack s) { return !lock; }
            });
        }
    }

    protected final class Ghost extends SlotItemHandler {
        public boolean shown = true;
        public Ghost(IItemHandler of, int i, int x, int y) { super(of, i, x, y); }
        @Override public boolean canTakeStack(EntityPlayer p) { return false; }
        @Override public boolean isItemValid(@Nonnull ItemStack s) { return false; }
        @Override public boolean isEnabled() { return shown; }
    }

    /** @param count of the picture; the stack is a copy */
    protected ItemStack picture(int slot, ItemStack held) { return ItemHandlerHelper.copyStackWithSize(held, 1); }
    protected boolean repeats() { return false; }
    protected void changed() {}
    /** from the screen; everything in it was sent by a client */
    public void message(NBTTagCompound t) {}

    private void show(Slot s, ItemStack held) {
        ((IItemHandlerModifiable) ((SlotItemHandler) s).getItemHandler()).setStackInSlot(s.getSlotIndex(), held.isEmpty() ? ItemStack.EMPTY : picture(s.slotNumber, held));
        changed();
    }

    @Override public boolean canDragIntoSlot(Slot s) { return !(s instanceof Ghost) && s.slotNumber != locked; }
    @Override public boolean canMergeSlot(ItemStack st, Slot s) { return !(s instanceof Ghost) && s.slotNumber != locked; }

    @Override
    public ItemStack slotClick(int id, int button, ClickType type, EntityPlayer p) {
        if (locked >= 0 && (type == ClickType.SWAP && button == locked - 27 || id == locked)) return ItemStack.EMPTY;
        if (id < 0 || id >= inventorySlots.size() || !(inventorySlots.get(id) instanceof Ghost)) return super.slotClick(id, button, type, p);
        if (type == ClickType.PICKUP) show(inventorySlots.get(id), button == 1 && p.inventory.getItemStack().isEmpty() ? ItemStack.EMPTY : p.inventory.getItemStack());
        else if (type == ClickType.QUICK_MOVE) show(inventorySlots.get(id), ItemStack.EMPTY);
        return ItemStack.EMPTY;
    }

    /** shift-click: into the first free picture */
    @Override
    public ItemStack transferStackInSlot(EntityPlayer p, int id) {
        ItemStack s = id < FIRST && id != locked ? inventorySlots.get(id).getStack() : ItemStack.EMPTY;
        if (s.isEmpty()) return ItemStack.EMPTY;
        Slot free = null;
        for (Slot g : inventorySlots) {
            if (!(g instanceof Ghost) || !((Ghost) g).isEnabled()) continue;
            if (!g.getHasStack()) { if (free == null) free = g; }
            else if (!repeats() && ItemHandlerHelper.canItemStacksStack(g.getStack(), s)) return ItemStack.EMPTY;
        }
        if (free != null) show(free, s);
        return ItemStack.EMPTY;
    }

    @Override public boolean canInteractWith(EntityPlayer p) { return hand == null || p.getHeldItem(hand).getItem() == kind; }
    protected final ItemStack edited() { return hand == null ? ItemStack.EMPTY : player.getHeldItem(hand); }
}

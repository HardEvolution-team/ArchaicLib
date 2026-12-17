package com.electrifiedded.archaiclib.modern.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

import java.util.HashMap;
import java.util.Map;

/** container of a {@link ModernMenus.Spec}; custom slots addressed by their MCreator index */
public class ModernMenu extends Container {
    public final ModernMenus.Spec spec;
    public final EntityPlayer player;
    public final int x, y, z;
    public final ItemStackHandler internal;
    private final Map<Integer, Slot> custom = new HashMap<>();
    private final Map<Integer, ModernMenus.Kind> kinds = new HashMap<>();
    private final int customCount;
    /** free per-menu state (MCreator menuState) */
    public final Map<String, Object> state = new HashMap<>();

    public ModernMenu(ModernMenus.Spec spec, EntityPlayer player, int x, int y, int z) {
        this.spec = spec;
        this.player = player;
        this.x = x; this.y = y; this.z = z;
        this.internal = new ItemStackHandler(spec.size());
        for (ModernMenus.SlotSpec s : spec.slots) {
            kinds.put(s.index, s.kind);
            custom.put(s.index, addSlotToContainer(new MSlot(s)));
        }
        customCount = inventorySlots.size();
        if (spec.invX >= 0) {
            for (int r = 0; r < 3; r++)
                for (int c = 0; c < 9; c++)
                    addSlotToContainer(new Slot(player.inventory, c + (r + 1) * 9, spec.invX + c * 18, spec.invY + r * 18));
            for (int c = 0; c < 9; c++) addSlotToContainer(new Slot(player.inventory, c, spec.invX + c * 18, spec.invY + 58));
        }
    }

    public ItemStack get(int index) { return internal.getStackInSlot(index); }
    public void set(int index, ItemStack s) { internal.setStackInSlot(index, s == null ? ItemStack.EMPTY : s); }
    /** slot.remove(n) */
    public void shrink(int index, int n) {
        ItemStack s = get(index).copy();
        s.shrink(n);
        set(index, s);
    }
    public int count(int index) { return get(index).getCount(); }

    @Override
    public boolean canInteractWith(EntityPlayer p) { return true; }

    @Override
    public boolean enchantItem(EntityPlayer p, int button) {
        if (p instanceof EntityPlayerMP && button >= 0 && button < spec.buttons.size()) {
            spec.logic.button((EntityPlayerMP) p, this, button);
            detectAndSendChanges();
            return true;
        }
        return false;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer p, int idx) {
        Slot slot = inventorySlots.get(idx);
        if (slot == null || !slot.getHasStack()) return ItemStack.EMPTY;
        ItemStack st = slot.getStack();
        ItemStack copy = st.copy();
        if (idx < customCount) {
            ModernMenus.Kind k = ((MSlot) slot).spec.kind;
            if (k == ModernMenus.Kind.DISPLAY) return ItemStack.EMPTY;
            if (!mergeItemStack(st, customCount, inventorySlots.size(), true)) return ItemStack.EMPTY;
            if (k == ModernMenus.Kind.OUTPUT) slot.onSlotChange(st, copy);
        } else {
            boolean moved = false;
            for (int i = 0; i < customCount && !moved; i++) {
                MSlot ms = (MSlot) inventorySlots.get(i);
                if (ms.spec.kind == ModernMenus.Kind.INPUT && ms.isItemValid(st)) moved = mergeItemStack(st, i, i + 1, false);
            }
            if (!moved) return ItemStack.EMPTY;
        }
        if (st.isEmpty()) slot.putStack(ItemStack.EMPTY); else slot.onSlotChanged();
        if (st.getCount() == copy.getCount()) return ItemStack.EMPTY;
        slot.onTake(p, st);
        return copy;
    }

    @Override
    public void onContainerClosed(EntityPlayer p) {
        super.onContainerClosed(p);
        spec.logic.closed(p, this);
        if (p.world.isRemote) return;
        for (ModernMenus.SlotSpec s : spec.slots) {
            if (s.kind != ModernMenus.Kind.INPUT) continue;
            ItemStack st = internal.getStackInSlot(s.index);
            if (st.isEmpty()) continue;
            internal.setStackInSlot(s.index, ItemStack.EMPTY);
            if (p.isEntityAlive() && !(p instanceof EntityPlayerMP && ((EntityPlayerMP) p).hasDisconnected())) p.inventory.placeItemBackInInventory(p.world, st);
            else p.dropItem(st, false);
        }
    }

    final class MSlot extends SlotItemHandler {
        final ModernMenus.SlotSpec spec;
        MSlot(ModernMenus.SlotSpec s) { super(internal, s.index, s.x, s.y); spec = s; }

        @Override public boolean isItemValid(ItemStack s) { return spec.kind == ModernMenus.Kind.INPUT; }
        @Override public boolean canTakeStack(EntityPlayer p) { return spec.kind != ModernMenus.Kind.DISPLAY; }

        @Override
        public ItemStack onTake(EntityPlayer p, ItemStack s) {
            ItemStack r = super.onTake(p, s);
            if (spec.kind == ModernMenus.Kind.OUTPUT && !p.world.isRemote) ModernMenu.this.spec.logic.taken(p, ModernMenu.this, spec.index, s);
            return r;
        }
    }
}

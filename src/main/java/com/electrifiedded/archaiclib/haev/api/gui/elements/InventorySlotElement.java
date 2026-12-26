package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import com.electrifiedded.archaiclib.haev.api.gui.SlotSink;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;

import java.util.function.IntUnaryOperator;

/**
 * A single slot backed by a vanilla {@link IInventory} (some tiles, e.g. the quarry, implement
 * {@code IInventory} directly rather than exposing an {@code IItemHandler}). Draws the slot texture
 * and adds the container slot, with an optional per-slot dynamic stack limit.
 *
 * <p>{@code x}/{@code y} are the top-left of the 18x18 cell; the item sits at {@code +1,+1}.
 */
public final class InventorySlotElement implements GuiElement {

    private final IInventory inv;
    private final int index;
    private final int x, y;
    private final IntUnaryOperator stackLimit; // nullable: index -> max stack size
    private net.minecraft.item.ItemStack hint = net.minecraft.item.ItemStack.EMPTY;
    private boolean bulk;
    private java.util.function.BooleanSupplier visible; // nullable: always shown
    private boolean extractOnly;

    /** Players can only take from this slot (the inventory's {@code isItemValidForSlot} is not enough: bulk
     *  clicks bypass it), e.g. a read-out of a storage item. */
    public InventorySlotElement extractOnly(boolean extractOnly) {
        this.extractOnly = extractOnly;
        return this;
    }

    /** Show the slot only while {@code visible} is true (scrolled grids); hidden slots can't be hovered or clicked. */
    public InventorySlotElement visibleIf(java.util.function.BooleanSupplier visible) {
        this.visible = visible;
        return this;
    }

    /**
     * A bulk-storage slot: unlimited stack size and a compact count overlay ({@code 1.2M}) instead of
     * the vanilla number that overflows the cell. For huge machine buffers (quarries, destroyers).
     */
    public InventorySlotElement bulk(boolean bulk) {
        this.bulk = bulk;
        return this;
    }

    /** Faded placeholder item drawn while the slot is empty. */
    public InventorySlotElement hint(net.minecraft.item.ItemStack hint) {
        this.hint = hint == null ? net.minecraft.item.ItemStack.EMPTY : hint.copy();
        return this;
    }

    public InventorySlotElement(IInventory inv, int index, int x, int y) {
        this(inv, index, x, y, null);
    }

    public InventorySlotElement(IInventory inv, int index, int x, int y, IntUnaryOperator stackLimit) {
        this.inv = inv;
        this.index = index;
        this.x = x;
        this.y = y;
        this.stackLimit = stackLimit;
    }

    @Override public Kind kind() { return Kind.SLOT; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return 18; }
    @Override public int height() { return 18; }

    @Override
    public void addSlots(SlotSink sink) {
        sink.add(bulk ? new BulkSlot() : new HintedSlot(), false);
    }

    private class HintedSlot extends Slot implements SlotElement.Hinted {
        HintedSlot() {
            super(inv, index, x + 1, y + 1);
        }

        @Override
        public int getSlotStackLimit() {
            return stackLimit != null ? stackLimit.applyAsInt(getSlotIndex()) : super.getSlotStackLimit();
        }

        @Override
        public boolean isItemValid(net.minecraft.item.ItemStack stack) {
            return !extractOnly && super.isItemValid(stack);
        }

        @Override
        public net.minecraft.item.ItemStack hint() {
            return hint;
        }

        @Override
        public boolean isEnabled() {
            return visible == null || visible.getAsBoolean();
        }
    }

    private final class BulkSlot extends HintedSlot implements SlotElement.Compact {
        @Override
        public int getSlotStackLimit() {
            return stackLimit != null ? super.getSlotStackLimit() : Integer.MAX_VALUE;
        }

        @Override
        public boolean canTakeStack(net.minecraft.entity.player.EntityPlayer player) {
            return true;
        }
    }
}

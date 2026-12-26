package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import com.electrifiedded.archaiclib.haev.api.gui.SlotSink;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;

import java.util.function.Predicate;

/**
 * A single item slot. Adding one to a GUI gives you BOTH the slot texture (drawn by the screen) and
 * the working container {@link net.minecraft.inventory.Slot} — the whole point of the constructor API.
 *
 * <p>{@code x}/{@code y} are the top-left of the cell; the item itself sits at {@code +1,+1} for a
 * normal 18x18 cell, or {@code +5,+5} for a {@link #big} 26x26 result cell (vanilla furnace output
 * look). A {@link #hint} item is drawn faded while the slot is empty to show what belongs there.
 */
public final class SlotElement implements GuiElement {

    /** Implemented by slots that show a faded placeholder item while empty. */
    public interface Hinted {
        ItemStack hint();
    }

    /**
     * Marker for bulk-storage slots holding more than a vanilla stack. The container mirrors their
     * exact count separately (the vanilla slot packet carries the count as a byte), handles their
     * clicks on the server only, and the screen draws the count compactly (1.2M) over the item.
     */
    public interface Compact {
    }

    /**
     * Marker for phantom (filter) slots: clicking with an item on the cursor stores a one-item copy,
     * clicking with an empty cursor clears it. Nothing is ever taken from or added to the player.
     */
    public interface Ghost {
    }

    /** Marker for slots drawn with the large 26x26 result frame. */
    public interface Big {
    }

    private final IItemHandler handler;
    private final int index;
    private final int x, y;
    private final Predicate<ItemStack> filter; // nullable
    private final int stackLimit;               // <=0 => handler/default
    private ItemStack hint = ItemStack.EMPTY;
    private boolean big;
    private boolean ghost;

    public SlotElement(IItemHandler handler, int index, int x, int y) {
        this(handler, index, x, y, null, -1);
    }

    public SlotElement(IItemHandler handler, int index, int x, int y, Predicate<ItemStack> filter, int stackLimit) {
        this.handler = handler;
        this.index = index;
        this.x = x;
        this.y = y;
        this.filter = filter;
        this.stackLimit = stackLimit;
    }

    /** Faded placeholder item drawn while the slot is empty. */
    public SlotElement hint(ItemStack hint) {
        this.hint = hint == null ? ItemStack.EMPTY : hint.copy();
        return this;
    }

    /** Use the large 26x26 result frame. */
    public SlotElement big(boolean big) {
        this.big = big;
        return this;
    }

    /** Make this a phantom filter slot (see {@link Ghost}). */
    public SlotElement ghost(boolean ghost) {
        this.ghost = ghost;
        return this;
    }

    @Override public Kind kind() { return Kind.SLOT; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return big ? 26 : 18; }
    @Override public int height() { return big ? 26 : 18; }

    @Override
    public void addSlots(SlotSink sink) {
        int off = big ? 5 : 1;
        sink.add(big ? new BigSlot(this, x + off, y + off)
                : ghost ? new GhostSlot(this, x + off, y + off) : new ConstructedSlot(this, x + off, y + off), false);
    }

    /** The container slot built from this element (filter, stack limit, hint). */
    public static class ConstructedSlot extends SlotItemHandler implements Hinted {
        private final SlotElement el;

        ConstructedSlot(SlotElement el, int px, int py) {
            super(el.handler, el.index, px, py);
            this.el = el;
        }

        @Override
        public boolean isItemValid(ItemStack stack) {
            if (el.filter != null && !el.filter.test(stack)) return false;
            return super.isItemValid(stack);
        }

        @Override
        public int getItemStackLimit(ItemStack stack) {
            return el.stackLimit > 0 ? Math.min(el.stackLimit, super.getItemStackLimit(stack)) : super.getItemStackLimit(stack);
        }

        @Override
        public ItemStack hint() {
            return el.hint;
        }
    }

    /** Same slot, flagged for the big result frame. */
    public static final class BigSlot extends ConstructedSlot implements Big {
        BigSlot(SlotElement el, int px, int py) {
            super(el, px, py);
        }
    }

    /** Phantom filter slot: nothing can be put in or taken out by normal means. */
    public static final class GhostSlot extends ConstructedSlot implements Ghost {
        GhostSlot(SlotElement el, int px, int py) {
            super(el, px, py);
        }

        @Override
        public boolean isItemValid(ItemStack stack) {
            return false;
        }

        @Override
        public boolean canTakeStack(net.minecraft.entity.player.EntityPlayer player) {
            return false;
        }

        @Override
        public int getItemStackLimit(ItemStack stack) {
            return 1;
        }
    }
}

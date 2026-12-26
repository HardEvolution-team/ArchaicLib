package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import net.minecraft.item.ItemStack;

import java.util.function.Supplier;

/**
 * A non-interactive item display (e.g. "current recipe output"). Renders the stack with its count,
 * shows the item tooltip on hover and exposes the stack to JEI (R/U on hover). {@code framed} adds a
 * slot frame so it looks like a read-only "ghost" slot.
 */
public final class ItemIconElement implements GuiElement {

    private final int x, y;
    private final Supplier<ItemStack> stack;
    private final boolean framed;

    public ItemIconElement(int x, int y, Supplier<ItemStack> stack, boolean framed) {
        this.x = x;
        this.y = y;
        this.stack = stack;
        this.framed = framed;
    }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return framed ? 18 : 16; }
    @Override public int height() { return framed ? 18 : 16; }

    public boolean framed() { return framed; }
    /** Top-left of the 16x16 item itself. */
    public int itemX() { return framed ? x + 1 : x; }
    public int itemY() { return framed ? y + 1 : y; }

    public ItemStack stack() {
        ItemStack s = stack == null ? null : stack.get();
        return s == null ? ItemStack.EMPTY : s;
    }
}

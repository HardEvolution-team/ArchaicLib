package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

import java.util.function.IntSupplier;

/** A status LED: {@code color} returns an RGB colour when lit, or {@code 0} when off. Glows when lit. */
public final class LampElement implements GuiElement {

    private final int x, y, size;
    private final IntSupplier color;

    public LampElement(int x, int y, int size, IntSupplier color) {
        this.x = x;
        this.y = y;
        this.size = Math.max(4, size);
        this.color = color;
    }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return size; }
    @Override public int height() { return size; }

    /** RGB when lit, 0 when off. */
    public int color() { return color == null ? 0 : color.getAsInt() & 0xFFFFFF; }
}

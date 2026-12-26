package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

import java.util.function.IntSupplier;

/**
 * A numeric text box (digits only). Click to focus, type, press Enter or click elsewhere to commit —
 * the new value travels to the server through the container's field protocol and is clamped to
 * {@code [min,max]} there. While unfocused the box mirrors {@code value} (a synced supplier), so
 * server-side changes (+/- buttons, other players) show up instantly.
 */
public final class IntFieldElement implements GuiElement {

    private final int index, x, y, w, h, min, max;
    private final IntSupplier value;

    public IntFieldElement(int index, int x, int y, int w, int h, int min, int max, IntSupplier value) {
        this.index = index;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.min = min;
        this.max = Math.max(min, max);
        this.value = value;
    }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    /** Index into the builder's field list (identifies the server-side setter). */
    public int index() { return index; }
    public int min() { return min; }
    public int max() { return max; }
    public int value() { return value.getAsInt(); }

    public int clamp(long v) {
        return (int) Math.max(min, Math.min(max, v));
    }
}

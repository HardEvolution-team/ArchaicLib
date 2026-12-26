package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

import java.util.function.Supplier;

/**
 * A dynamic text label drawn each frame at ({@code x},{@code y}) in {@code color}. The text is a
 * {@link Supplier} so live values (energy, progress) can appear without any client code in the tile.
 * Zero width/height so it never affects window auto-sizing.
 */
public final class LabelElement implements GuiElement {

    private final int x, y, color;
    private final Supplier<String> text;

    public LabelElement(int x, int y, int color, Supplier<String> text) {
        this.x = x;
        this.y = y;
        this.color = color;
        this.text = text;
    }

    @Override public Kind kind() { return Kind.LABEL; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return 0; }
    // One text line tall, so auto-layout leaves room below labels (don't overlap the inventory).
    @Override public int height() { return 9; }

    public int color() { return color; }
    public String text() { String s = text.get(); return s == null ? "" : s; }
}

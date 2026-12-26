package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Rich text: live text + live colour, alignment inside a box of {@code width}, optional shadow and
 * scale. A {@code null}/negative colour means "the theme's text colour". Long text is not wrapped;
 * pass a shorter supplier or a wider box.
 */
public final class TextElement implements GuiElement {

    public enum Align { LEFT, CENTER, RIGHT }

    private final int x, y, w;
    private final Align align;
    private final IntSupplier color;   // returns <0 for theme colour
    private final Supplier<String> text;
    private boolean shadow;
    private float scale = 1f;

    public TextElement(int x, int y, int w, Align align, IntSupplier color, Supplier<String> text) {
        this.x = x;
        this.y = y;
        this.w = Math.max(0, w);
        this.align = align == null ? Align.LEFT : align;
        this.color = color;
        this.text = text;
    }

    public TextElement shadow(boolean shadow) { this.shadow = shadow; return this; }
    public TextElement scale(float scale) { this.scale = Math.max(0.25f, scale); return this; }

    @Override public Kind kind() { return Kind.LABEL; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return Math.round(9 * scale); }

    public Align align() { return align; }
    public int color() { return color == null ? -1 : color.getAsInt(); }
    public boolean shadow() { return shadow; }
    public float scale() { return scale; }
    public String text() { String s = text == null ? null : text.get(); return s == null ? "" : s; }
}

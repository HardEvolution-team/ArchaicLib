package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

/** A decorative box for grouping controls: sunken inset, raised plate, dark display or thin frame. */
public final class PanelElement implements GuiElement {

    public enum Style { SUNKEN, RAISED, DARK, FRAME }

    private final int x, y, w, h;
    private final Style style;

    public PanelElement(int x, int y, int w, int h, Style style) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.style = style == null ? Style.SUNKEN : style;
    }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public Style style() { return style; }
}

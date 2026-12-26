package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

import java.util.List;
import java.util.function.Supplier;

/**
 * An invisible hover region: when the mouse is over ({@code x},{@code y},{@code w},{@code h}) the
 * screen draws the supplied lines as a tooltip. Draws nothing otherwise.
 */
public final class TooltipElement implements GuiElement {

    private final int x, y, w, h;
    private final Supplier<List<String>> lines;

    public TooltipElement(int x, int y, int w, int h, Supplier<List<String>> lines) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.lines = lines;
    }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public List<String> lines() { return lines.get(); }
}

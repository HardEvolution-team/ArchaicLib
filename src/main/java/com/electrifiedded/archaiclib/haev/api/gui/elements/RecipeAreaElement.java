package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

/**
 * An invisible hotspot that opens the recipe viewer (JEI/HEI) on the given category uids when
 * clicked, with a "Show Recipes" tooltip. Inert when no recipe viewer is installed.
 */
public final class RecipeAreaElement implements GuiElement {

    private final int x, y, w, h;
    private final String[] uids;

    public RecipeAreaElement(int x, int y, int w, int h, String... uids) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.uids = uids == null ? new String[0] : uids.clone();
    }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public String[] uids() { return uids.clone(); }
}

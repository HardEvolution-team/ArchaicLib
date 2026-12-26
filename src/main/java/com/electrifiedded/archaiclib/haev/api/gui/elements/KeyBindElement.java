package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

/**
 * A key-binding button for a named client action ({@code bindId}). Click it, then press a key: the key
 * is stored client-side ({@code GuiKeyBinds}, persisted in {@code config/archaiclib/keybinds.cfg}) and
 * pressing it in game fires the handlers registered for that id. Right click (or Backspace/Delete while
 * waiting) clears the binding, Escape cancels.
 *
 * <p>Pure layout data: no server round-trip, nothing to sync. Bind ids are global strings, so one id
 * shared by several GUIs (e.g. {@code "icwth.armor.legs.speed"}) is one binding.
 */
public final class KeyBindElement implements GuiElement {

    private final String bindId;
    private final int x, y, w, h;

    public KeyBindElement(String bindId, int x, int y, int w, int h) {
        this.bindId = bindId;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    @Override public Kind kind() { return Kind.BUTTON; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public String bindId() { return bindId; }
}

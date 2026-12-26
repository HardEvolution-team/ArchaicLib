/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.gui.client;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.*;

import java.io.IOException;
import java.util.List;

/** A screen without slots, made of the parts of a {@link Panel}. */
public abstract class PanelGui extends GuiScreen {
    protected final Panel p = new Panel();
    protected int w, h;
    protected PanelGui(int w, int h) { this.w = w; this.h = h; }

    /** add the parts; again after the window was resized */
    protected abstract void parts();
    /** what is behind the parts */
    protected abstract void behind(int mx, int my, float partial);
    protected void front(int mx, int my, float partial) {}
    /** false closes the screen */
    protected boolean stays() { return true; }

    @Override public boolean doesGuiPauseGame() { return false; }
    @Override public void initGui() { Keyboard.enableRepeatEvents(true); p.left = (width - w) / 2; p.top = (height - h) / 2; again(); }
    protected final void again() { p.clear(); parts(); }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); }
    protected final void close() { mc.displayGuiScreen(null); }
    @Override public void updateScreen() { if (!stays()) { close(); return; } p.tick(); }
    @Override
    protected void keyTyped(char c, int k) throws IOException {
        if (k != Keyboard.KEY_ESCAPE && p.key(c, k)) return;
        if (k == Keyboard.KEY_ESCAPE || k == Keyboard.KEY_RETURN || k == mc.gameSettings.keyBindInventory.getKeyCode()) close();
    }
    @Override protected void mouseClicked(int x, int y, int b) throws IOException { p.press(x, y, b); }
    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int d = Integer.signum(Mouse.getEventDWheel());
        if (d != 0) scrolled(Mouse.getEventX() * width / mc.displayWidth, height - Mouse.getEventY() * height / mc.displayHeight - 1, d);
    }
    protected void scrolled(int mx, int my, int d) { p.wheel(mx, my, d); }
    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        GlStateManager.color(1, 1, 1, 1);
        behind(mx, my, partial);
        p.draw(mx, my);
        front(mx, my, partial);
        List<String> l = p.tooltip(mx, my);
        if (!l.isEmpty()) drawHoveringText(l, mx, my);
    }
}

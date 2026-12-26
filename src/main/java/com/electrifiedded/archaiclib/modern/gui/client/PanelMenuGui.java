/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.gui.client;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.inventory.Container;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.*;

import java.io.IOException;
import java.util.List;

/** A screen with slots and the parts of a {@link Panel}. */
public abstract class PanelMenuGui extends GuiContainer {
    public static ResourceLocation inventory = new ResourceLocation("create:textures/gui/player_inventory.png");
    protected final Panel p = new Panel();
    protected PanelMenuGui(Container c, int w, int h) { super(c); xSize = w; ySize = h; }

    protected abstract void parts();
    protected abstract void behind(int mx, int my, float partial);
    protected void front(int mx, int my) {}
    protected final void again() { p.clear(); parts(); }
    /** Create's picture of the player's items; the first slot is at x + 8, y + 18 */
    protected final void inventory(int x, int y) { p.sheet(inventory, x, y, 0, 0, 176, 108); fontRenderer.drawString(mc.player.inventory.getDisplayName().getUnformattedText(), guiLeft + x + 8, guiTop + y + 6, 0x404040); }

    @Override public void initGui() { super.initGui(); Keyboard.enableRepeatEvents(true); p.left = guiLeft; p.top = guiTop; again(); }
    @Override public void onGuiClosed() { super.onGuiClosed(); Keyboard.enableRepeatEvents(false); }
    @Override public void updateScreen() { super.updateScreen(); p.tick(); }
    @Override protected void keyTyped(char c, int k) throws IOException { if (k == Keyboard.KEY_ESCAPE || !p.key(c, k)) super.keyTyped(c, k); }
    @Override protected void mouseClicked(int x, int y, int b) throws IOException { if (!p.press(x, y, b)) super.mouseClicked(x, y, b); }
    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int d = Integer.signum(Mouse.getEventDWheel());
        if (d != 0) scrolled(Mouse.getEventX() * width / mc.displayWidth, height - Mouse.getEventY() * height / mc.displayHeight - 1, d);
    }
    protected void scrolled(int mx, int my, int d) { p.wheel(mx, my, d); }
    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mx, int my) {
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        behind(mx, my, partial);
        p.draw(mx, my);
        GlStateManager.color(1, 1, 1, 1);
    }
    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        super.drawScreen(mx, my, partial);
        front(mx, my);
        List<String> l = p.tooltip(mx, my);
        if (!l.isEmpty() && mc.player.inventory.getItemStack().isEmpty()) drawHoveringText(l, mx, my);
        else renderHoveredToolTip(mx, my);
    }
}

/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Vec3d;

import javax.annotation.Nullable;

/** Shows what the player does. */
public final class InputWindowElement extends PonderElement.Overlay {
    /** something of 16 x 16 pixels */
    public interface Icon { void draw(int x, int y); }
    private final Vec3d at;
    private final Pointing direction;
    @Nullable private String key;
    @Nullable private Icon icon;
    private ItemStack item = ItemStack.EMPTY;

    InputWindowElement(Vec3d at, Pointing d) { this.at = at; direction = d; }
    public InputWindowElement withItem(ItemStack s) { item = s; return this; }
    public InputWindowElement leftClick() { return showing(PonderDraw.Icons.LMB); }
    public InputWindowElement rightClick() { return showing(PonderDraw.Icons.RMB); }
    public InputWindowElement scroll() { return showing(PonderDraw.Icons.SCROLL); }
    public InputWindowElement showing(Icon i) { icon = i; return this; }
    public InputWindowElement whileSneaking() { key = "sneak_and"; return this; }
    public InputWindowElement whileCTRL() { key = "ctrl_and"; return this; }

    @Override
    protected void draw(PonderScene s, GuiPonder g, float partial, float fade) {
        if (fade < 1 / 16f) return;
        FontRenderer font = g.font();
        float x = (direction == Pointing.RIGHT ? -10 : direction == Pointing.LEFT ? 10 : 0) * (1 - fade), y = (direction == Pointing.DOWN ? -10 : direction == Pointing.UP ? 10 : 0) * (1 - fade);
        String text = key == null ? "" : I18n.format("archaiclib.ponder." + key);
        int t = key == null ? 0 : font.getStringWidth(text), w = t + (icon == null ? 0 : 24) + (item.isEmpty() ? 0 : 24), h = icon == null && item.isEmpty() ? 0 : 24;
        double[] p = s.toScreen(at, partial);
        GlStateManager.pushMatrix();
        GlStateManager.translate(p[0] + x, p[1] + y, 400);
        PonderDraw.speech(0, 0, w, h, false, direction, true);
        GlStateManager.translate(0, 0, 100);
        if (key != null) PonderDraw.text(font, text, 2, (h - font.FONT_HEIGHT) / 2 + 2, PonderDraw.alpha(0xffeeeeee, fade));
        if (icon != null) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(t, 0, 0);
            GlStateManager.scale(1.5f, 1.5f, 1.5f);
            GlStateManager.color(1, 1, 1, 1);
            icon.draw(0, 0);
            GlStateManager.popMatrix();
        }
        if (!item.isEmpty()) PonderDraw.item(item, t + (icon == null ? 0 : 24), 0, 1.5f);
        GlStateManager.popMatrix();
    }
}

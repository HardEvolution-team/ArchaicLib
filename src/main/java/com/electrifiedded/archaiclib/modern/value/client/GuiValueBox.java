/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.value.client;

import com.electrifiedded.archaiclib.modern.value.*;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.init.SoundEvents;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.input.Mouse;

/** Slider that stays open while the "use" key is held; releasing it sends the value. */
public final class GuiValueBox extends GuiScreen {
    private static final int GAP = 4;
    private final TileEntity tile;
    private final IValueBox box;
    private final BlockPos pos;
    private final String[] rows;
    private final int max, step, scale;
    private int label, bar, w, h, left, top, ticks, row, column, quiet;
    private boolean placed;

    private final net.minecraft.util.EnumFacing side;
    private final int number;
    public GuiValueBox(TileEntity t, IValueBox b, net.minecraft.util.EnumFacing side, int number) {
        this.number = number;
        this.side = side;
        tile = t;
        box = b;
        pos = t.getPos();
        rows = box.valueRows();
        max = box.valueColumns();
        step = Math.max(1, box.valueMilestone());
        scale = max > 128 ? 1 : 2;
        row = box.valueRow();
        column = box.valueColumn();
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override
    public void initGui() {
        label = 0;
        for (String s : rows) label = Math.max(label, fontRenderer.getStringWidth(s));
        bar = (max + 1) * scale + 1 + (max / step + 1) * GAP;
        w = label + 14 + bar + 10;
        h = rows.length * 11;
        left = (width - w) / 2;
        top = (height - h) / 2;
        if (!placed) { placed = true; cursorTo(row, column); }
    }

    /** LWJGL 2 counts y from the bottom; Cleanroom's replacement takes it from the top in setCursorPosition alone. Learned from the result. */
    private static boolean fromTop;
    private int wantY = -1, tries;

    private void cursorTo(int r, int c) {
        wantY = (int) (mc.displayHeight - (y(r) + .5) * mc.displayHeight / height);
        tries = 0;
        move((int) ((x(c) + .5) * mc.displayWidth / width));
    }
    private void move(int px) { Mouse.setCursorPosition(px, fromTop ? mc.displayHeight - wantY : wantY); }

    /** @return true once the cursor is where it was put; until then its place says nothing about the player's choice */
    private boolean settled() {
        if (wantY < 0) return true;
        int now = Mouse.getY();
        if (Math.abs(now - wantY) <= 2 || ++tries > 10) wantY = -1;
        else if (Math.abs(now - (mc.displayHeight - wantY)) <= 2) { fromTop = !fromTop; move(Mouse.getX()); }
        return false;
    }

    private int x(int c) {
        int x = left + (Math.max(1, c) - 1) / step * GAP + c * scale + 1 + label + 18;
        if (c % step == 0) x += GAP / 2;
        return c > 0 ? x + GAP : x;
    }
    private int y(int r) { return top + r * 11 + 5; }

    private void pick(int mx, int my) {
        int r = MathHelper.clamp((my - top) / 11, 0, rows.length - 1), best = 0;
        for (int c = 0; c <= max; c += isShiftKeyDown() ? step : 1) if (Math.abs(x(c) - mx) < Math.abs(x(best) - mx)) best = c;
        if (r == row && best == column) return;
        row = r;
        column = best;
        if (quiet > 0) return;
        quiet = 1;
        mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.BLOCK_NOTE_HAT, 1.15f + .35f * column / Math.max(1, max)));
    }

    @Override
    public void updateScreen() {
        ticks++;
        if (quiet > 0) quiet--;
        if (tile.isInvalid() || mc.player.getDistanceSqToCenter(pos) > 100) { mc.displayGuiScreen(null); return; }
        // a mouse button ends in mouseReleased
        if (mc.gameSettings.keyBindUseItem.getKeyCode() >= 0 && !GameSettings.isKeyDown(mc.gameSettings.keyBindUseItem)) confirm();
    }

    @Override protected void mouseClicked(int x, int y, int b) {}
    @Override protected void mouseReleased(int x, int y, int b) { if (b == mc.gameSettings.keyBindUseItem.getKeyCode() + 100) { if (wantY < 0) pick(x, y); confirm(); } }

    @Override
    public void handleMouseInput() throws java.io.IOException {
        int d = Integer.signum(Mouse.getEventDWheel());
        if (d != 0) { column = MathHelper.clamp(column + d * (isShiftKeyDown() ? step : 1), 0, max); cursorTo(row, column); return; }
        super.handleMouseInput();
    }

    private void confirm() {
        ValueBoxes.send(pos, side, number, row, column);
        mc.displayGuiScreen(null);
    }

    // ---- drawing ----

    private void part(int x, int y, int u, int v, int pw, int ph) { drawTexturedModalRect(x, y, u, v, pw, ph); }
    private void fill(int x, int y, int fw, int fh, int u, int v, int pw, int ph) { drawScaledCustomSizeModalRect(x, y, u, v, pw, ph, fw, fh, 256, 256); }

    private void frame(int x, int y, int fw, int fh) {
        part(x, y, 65, 9, 4, 4); part(x + fw - 4, y, 70, 9, 4, 4); part(x, y + fh - 4, 65, 19, 4, 4); part(x + fw - 4, y + fh - 4, 70, 19, 4, 4);
        if (fh > 8) { fill(x, y + 4, 3, fh - 8, 65, 14, 3, 4); fill(x + fw - 3, y + 4, 3, fh - 8, 71, 14, 3, 4); }
        for (int i = 0; i < fw - 8; i += 256) { int n = Math.min(256, fw - 8 - i); part(x + 4 + i, y, 0, 24, n, 3); part(x + 4 + i, y + fh - 3, 0, 27, n, 3); }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawRect(0, 0, width, height, (int) (0x50 * Math.min(1, (ticks + partial) / 20)) << 24 | 0x101010);
        String title = I18n.format(box.valueTitle()), tip = I18n.format(ValueBoxClient.releaseKey, GameSettings.getKeyDisplayString(mc.gameSettings.keyBindUseItem.getKeyCode()));
        int text = Math.max(fontRenderer.getStringWidth(title), fontRenderer.getStringWidth(tip));
        int bg = Math.max(w + 13, text + 10), shown = (int) (bg * Math.min(1, (ticks + partial) / 4)), mid = left - 11 + (w + 13) / 2;
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        mc.getTextureManager().bindTexture(ValueBoxClient.sheet);
        fill(mid - shown / 2, top - 17, shown, h + 33, 80, 9, 1, 1);
        if (shown > text) {
            fontRenderer.drawString(title, mid - fontRenderer.getStringWidth(title) / 2, top - 14, 0xDDDDDD);
            fontRenderer.drawString(tip, mid - fontRenderer.getStringWidth(tip) / 2, top + h + 6, 0xDDDDDD);
            GlStateManager.color(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(ValueBoxClient.sheet);
        }
        int bx = left + label + 18;
        frame(bx - 4, top - 3, bar + 8, h + 5);
        fill(bx - 1, top, bar + 2, h - 1, 75, 9, 1, 1);
        for (int r = 0; r < rows.length; r++) {
            int y = top + r * 11;
            part(left - 4, y, 0, 31, Math.min(161, label + 8), 11);
            for (int i = 0; i < bar; i += 248) part(bx + i, y + 1, 7, 0, Math.min(248, bar - i), 8);
            for (int m = 0; m <= max / step; m++) part(bx + m * (GAP + step * scale), y + 1, 0, 0, 7, 8);
        }
        frame(left - 7, top - 3, label + 14, h + 5);
        for (int r = 0; r < rows.length; r++) fontRenderer.drawString(rows[r], left, top + r * 11 + 1, 0x442000);
        if (ticks < 1) return;
        if (settled()) pick(mx, my);
        String s = box.valueText(row, column);
        int cw = fontRenderer.getStringWidth(s) / 2 * 2 + 3, cx = x(column) - cw / 2, cy = y(row) - 7;
        GlStateManager.color(1, 1, 1, 1);
        mc.getTextureManager().bindTexture(ValueBoxClient.sheet);
        part(cx - 3, cy, 0, 9, 3, 14);
        for (int i = 0; i < cw; i += 56) part(cx + i, cy, 4, 9, Math.min(56, cw - i), 14);
        part(cx + cw, cy, 61, 9, 3, 14);
        fontRenderer.drawString(s, cx + 2, cy + 3, 0x442000);
        GlStateManager.color(1, 1, 1, 1);
    }
}

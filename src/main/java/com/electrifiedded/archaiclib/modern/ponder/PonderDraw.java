/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Boxes, streaks and pictures of the screens. */
public final class PonderDraw {
    private PonderDraw() {}
    static final ResourceLocation WIDGETS = new ResourceLocation("archaiclib", "textures/gui/ponder/widgets.png"), LOGO = new ResourceLocation("archaiclib", "textures/gui/ponder/logo.png");
    static final int FLAT = 0xff000000, TEXT = 0xffeeeeee, DARKER = 0xffa3a3a3, ACCENT = 0xffddeeff, IDLE = 0x40ffeedd, IDLE2 = 0x20ffeedd;

    public enum Icons implements InputWindowElement.Icon {
        LEFT(0, 2), CLOSE(1, 2), RIGHT(2, 2), IDENTIFY(3, 2), REPLAY(4, 2), SLOW(6, 2), DISABLE(8, 3), CONFIRM(10, 3), LMB(0, 4), SCROLL(1, 4), RMB(2, 4);
        private final int u, v;
        Icons(int c, int r) { u = c * 16; v = r * 16; }
        @Override public void draw(int x, int y) { Minecraft.getMinecraft().getTextureManager().bindTexture(WIDGETS); GlStateManager.enableBlend(); Gui.drawModalRectWithCustomSizedTexture(x, y, u, v, 16, 16, 256, 256); }
    }

    static int alpha(int c, float a) { int n = (int) ((c >>> 24) * Math.max(0, Math.min(1, a))); return c & 0xffffff | n << 24; }
    static int mix(int a, int b, float w) {
        int c = 0;
        for (int i = 0; i < 32; i += 8) c |= (int) ((a >>> i & 255) + ((b >>> i & 255) - (a >>> i & 255)) * w) << i;
        return c;
    }
    static void text(FontRenderer f, String s, float x, float y, int c) { if (c >>> 24 > 8) f.drawString(s, x, y, c, false); }
    static void centered(FontRenderer f, String s, float x, float y, int c) { text(f, s, x - f.getStringWidth(s) / 2, y, c); }
    static int split(FontRenderer f, String s, int x, int y, int w, int c) { for (String l : f.listFormattedStringToWidth(s, w)) { text(f, l, x, y, c); y += 9; } return y; }

    private static void begin() {
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
    }
    private static void end() { GlStateManager.shadeModel(GL11.GL_FLAT); GlStateManager.enableCull(); GlStateManager.enableAlpha(); GlStateManager.enableTexture2D(); GlStateManager.color(1, 1, 1, 1); }
    private static void quad(BufferBuilder b, double x, double y, double X, double Y, int top, int bottom) { point(b, x, y, top); point(b, x, Y, bottom); point(b, X, Y, bottom); point(b, X, y, top); }
    private static void point(BufferBuilder b, double x, double y, int c) { b.pos(x, y, 0).color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex(); }

    public static void gradient(double x, double y, double X, double Y, int top, int bottom) {
        begin();
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        quad(b, x, y, X, Y, top, bottom);
        Tessellator.getInstance().draw();
        end();
    }
    /** a frame around that size, 4 pixels wide */
    public static void box(double x, double y, double w, double h, int back, int top, int bottom) {
        begin();
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        double l = x - 3, t = y - 3, r = x + w + 3, u = y + h + 3;
        quad(b, l, t - 1, r, u + 1, back, back);
        quad(b, l - 1, t, l, u, back, back);
        quad(b, r, t, r + 1, u, back, back);
        quad(b, l, t, r, t + 1, top, top);
        quad(b, l, u - 1, r, u, bottom, bottom);
        quad(b, l, t + 1, l + 1, u - 1, top, bottom);
        quad(b, r - 1, t + 1, r, u - 1, top, bottom);
        Tessellator.getInstance().draw();
        end();
    }
    static void streak(float angle, double x, double y, int breadth, int length) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.rotate(angle - 90, 0, 0, 1);
        int w = breadth / 2, a = (int) (.5 * length), b = (int) (.75 * length);
        gradient(-w, 0, w, a, 0x9f101010, 0x80101010);
        gradient(-w, a, w, b, 0x80101010, 0x10101010);
        gradient(-w, b, w, length, 0x10101010, 0x00101010);
        GlStateManager.popMatrix();
    }
    static void arrow(double x, double y, double w, double h, double indent, int from, int to) {
        x -= indent;
        begin();
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        double m = y + h / 2;
        for (int i = 0; i < 2; i++) {
            double e = i == 0 ? y : y + h;
            point(b, x, m, from); point(b, x + indent, e, from); point(b, x + w + indent, e, to); point(b, x + w, m, to);
        }
        Tessellator.getInstance().draw();
        end();
    }
    /** @param stay the matrix stays at the corner of the box */
    static void speech(int x, int y, int w, int h, boolean bright, Pointing p, boolean stay) {
        if (!stay) GlStateManager.pushMatrix();
        int bx = x, by = y, dx = x, dy = y, turn = 0, top = bright ? 0xf0c0c0ff : IDLE, bottom = bright ? 0xa0c0c0ff : IDLE2, c;
        switch (p) {
            case LEFT: turn = 90; bx += 10; by -= h / 2; dx += 1; dy -= 4; c = mix(top, bottom, .5f); break;
            case RIGHT: turn = 270; bx -= w + 10; by -= h / 2; dx -= 9; dy -= 4; c = mix(top, bottom, .5f); break;
            case UP: turn = 180; bx -= w / 2; by += 10; dx -= 4; dy += 1; c = top; break;
            default: bx -= w / 2; by -= h + 10; dx -= 4; dy -= 9; c = bottom;
        }
        box(bx, by, w, h, FLAT, top, bottom);
        GlStateManager.pushMatrix();
        GlStateManager.translate(dx + 4, dy + 4, 10);
        GlStateManager.rotate(turn, 0, 0, 1);
        GlStateManager.translate(-4, -4, 0);
        Minecraft.getMinecraft().getTextureManager().bindTexture(WIDGETS);
        GlStateManager.enableBlend();
        GlStateManager.disableLighting();
        GlStateManager.color(1, 1, 1, 1);
        Gui.drawModalRectWithCustomSizedTexture(0, 0, 0, 24, 8, 8, 256, 256);
        GlStateManager.color((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
        Gui.drawModalRectWithCustomSizedTexture(0, 0, 8, 24, 8, 8, 256, 256);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.popMatrix();
        if (stay) GlStateManager.translate(bx, by, 0); else GlStateManager.popMatrix();
    }
    static void item(ItemStack s, double x, double y, float size) {
        if (s.isEmpty()) return;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(size, size, 1);
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableDepth();
        RenderItem r = Minecraft.getMinecraft().getRenderItem();
        float z = r.zLevel;
        r.zLevel = -90;
        try { r.renderItemIntoGUI(s, 0, 0); } catch (RuntimeException e) { PonderWorld.LOG.debug("{} has no picture", s, e); }
        r.zLevel = z;
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.popMatrix();
    }
}

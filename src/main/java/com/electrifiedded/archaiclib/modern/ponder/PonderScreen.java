/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.*;

import javax.annotation.Nullable;
import java.util.*;

/** What the screens have in common: buttons and a way back. */
abstract class PonderScreen extends GuiScreen {
    final class Button {
        final int x, y;
        @Nullable final InputWindowElement.Icon icon;
        ItemStack item = ItemStack.EMPTY;
        @Nullable PonderTag tag;
        final Runnable click;
        @Nullable KeyBinding key;
        @Nullable String hint;
        int top = 0x60c0c0ff, bottom = 0x30c0c0ff;
        boolean flash, active = true;
        float fade = 1;
        private float glow;
        Button(int x, int y, @Nullable InputWindowElement.Icon i, Runnable r) { this.x = x; this.y = y; icon = i; click = r; buttons.add(this); }
        Button key(KeyBinding k) { key = k; return this; }
        Button hint(String s) { hint = s; return this; }
        boolean over(int mx, int my) { return fade > .1f && mx >= x && my >= y && mx < x + 20 && my < y + 20; }
        void draw(int mx, int my) {
            if (fade < .1f) return;
            glow += ((flash ? 1 : 0) - glow) * .2f;
            boolean o = active && over(mx, my);
            int a = !active ? 0x80909090 : o ? 0xf0c0c0ff : top, b = !active ? 0x20909090 : o ? 0xa0c0c0ff : bottom;
            if (glow > .1f) { float s = (.5f + .5f * (float) Math.sin(Minecraft.getSystemTime() / 500.)) * glow; a = PonderDraw.mix(a, 0xf6ffffff, s); b = PonderDraw.mix(b, 0xc69b9b9b, s); }
            GlStateManager.pushMatrix();
            GlStateManager.translate(0, 5 * (1 - fade), 420);
            PonderDraw.box(x + 2, y + 2, 16, 16, PonderDraw.alpha(PonderDraw.FLAT, fade), PonderDraw.alpha(a, fade), PonderDraw.alpha(b, fade));
            if (icon != null) { int c = PonderDraw.mix(a, 0xffffffff, .5f); GlStateManager.color((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, fade); icon.draw(x + 2, y + 2); GlStateManager.color(1, 1, 1, 1); }
            if (tag != null) tag.draw(x + 2, y + 2);
            else PonderDraw.item(item, x - 2, y - 2, 1.5f);
            if (key != null) {
                GlStateManager.translate(0, 0, 200);
                PonderDraw.centered(fontRenderer, key.getDisplayName().toLowerCase(Locale.ROOT), x + 18, y + 14, PonderDraw.alpha(PonderDraw.DARKER, fade));
            }
            GlStateManager.popMatrix();
        }
    }
    final List<Button> buttons = new ArrayList<>();
    @Nullable final GuiScreen before;
    @Nullable private Button back;
    private Lerped arrow = new Lerped(0, .075f);

    PonderScreen(@Nullable GuiScreen before) { this.before = before; }
    FontRenderer font() { return fontRenderer; }
    static String tr(String k, Object... a) { return I18n.format("archaiclib.ponder." + k, a); }

    @Override
    public void initGui() {
        buttons.clear();
        back = null;
        if (before == null) return;
        back = new Button(31, height - 51, before instanceof GuiPonder ? null : before instanceof PonderScreen ? PonderDraw.Icons.IDENTIFY : PonderDraw.Icons.DISABLE, this::back);
        if (before instanceof GuiPonder) back.item = ((GuiPonder) before).stack;
        back.hint(tr(before instanceof PonderScreen ? "think_back" : "exit"));
    }
    void back() { closed(); mc.displayGuiScreen(before); }
    void closed() {}
    void open(GuiScreen s) { if (s != null) mc.displayGuiScreen(s); }
    @Override public boolean doesGuiPauseGame() { return true; }
    @Override public void updateScreen() { boolean o = back != null && back.over(cursorX(), cursorY()); arrow.chase(o ? 1 : 0, 1); arrow.tick(); }

    @Override
    protected void keyTyped(char c, int k) {
        if (k == Keyboard.KEY_BACK && before != null) { back(); return; }
        if (k == 1) { closed(); mc.displayGuiScreen(null); if (mc.currentScreen == null) mc.setIngameFocus(); return; }
        for (Button b : new ArrayList<>(buttons)) if (b.key != null && b.key.getKeyCode() == k && b.active && b.fade > .1f) { b.click.run(); return; }
    }
    @Override
    protected void mouseClicked(int x, int y, int n) {
        for (Button b : new ArrayList<>(buttons)) if (b.active && b.over(x, y)) { mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.getMasterRecord(net.minecraft.init.SoundEvents.UI_BUTTON_CLICK, 1)); b.click.run(); return; }
    }

    static int cursorX() { Minecraft m = Minecraft.getMinecraft(); return Mouse.getX() * new ScaledResolution(m).getScaledWidth() / Math.max(1, m.displayWidth); }
    static int cursorY() { Minecraft m = Minecraft.getMinecraft(); int h = new ScaledResolution(m).getScaledHeight(); return h - Mouse.getY() * h / Math.max(1, m.displayHeight) - 1; }

    void widgets(int mx, int my, float partial) {
        if (back != null) {
            double x = -9 + 30 * arrow.get(partial);
            if (x + 30 < back.x) PonderDraw.arrow(x + 30, height - 51, 51 - x - 30, 20, 5, 0x80aa9999, 0x30aa9999);
            PonderDraw.arrow(x, height - 51, 30, 20, 5, 0x80aa9999, 0x30aa9999);
            PonderDraw.arrow(x - 30, height - 51, 30, 20, 5, 0x80aa9999, 0x30aa9999);
        }
        for (Button b : buttons) b.draw(mx, my);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 0, 600);
        for (Button b : buttons) if (b.hint != null && b.over(mx, my)) PonderDraw.text(fontRenderer, b.hint, Math.max(4, b.x + 10 - fontRenderer.getStringWidth(b.hint) / 2), height - 16, PonderDraw.DARKER);
        GlStateManager.popMatrix();
    }
    void tooltip(ItemStack s, int x, int y) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 0, 500);
        renderToolTip(s, x, y);
        GlStateManager.popMatrix();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
    }

    /** places of things in rows around the middle */
    static int[][] rows(int n, int rows) {
        int[][] l = new int[n][];
        int i = 0, h = rows * 36 - 8;
        for (int r = 0; r < rows; r++) {
            int c = n / rows + (r < n % rows ? 1 : 0), w = c * 36 - 8;
            for (int k = 0; k < c; k++) l[i++] = new int[]{-(w / 2) + k * 36 + 4, -(h / 2) + r * 36 + 4};
        }
        return l;
    }
    static int wide(int n, int rows) { return ((n + rows - 1) / rows) * 36 - 8; }

    /** a button for something that may have scenes */
    void subject(ResourceLocation id, int x, int y, @Nullable PonderTag from) {
        boolean scenes = PonderIndex.subjects().contains(id);
        Button b = new Button(x, y, null, () -> { if (scenes) open(GuiPonder.of(id, this, from)); });
        b.item = PonderIndex.stack(id);
        if (scenes) return;
        b.top = id.getNamespace().equals("minecraft") ? 0x505000ff : 0x70984500;
        b.bottom = id.getNamespace().equals("minecraft") ? 0x5028007f : 0x70692400;
    }

    /** the scenes of one group */
    static final class Tag extends PonderScreen {
        private final PonderTag tag;
        private int area, wide, tall;
        Tag(PonderTag t, @Nullable GuiScreen before) { super(before); tag = t; }
        @Override
        public void initGui() {
            super.initGui();
            List<ResourceLocation> l = new ArrayList<>();
            for (ResourceLocation s : tag.subjects) { ItemStack i = PonderIndex.stack(s); if (!i.isEmpty() && !ItemStack.areItemsEqual(i, tag.main)) l.add(s); }
            int rows = Math.max(1, Math.min(3, (l.size() + 10) / 11));
            area = (int) (.15 * height + 85);
            wide = wide(l.size(), rows);
            tall = rows * 36 - 8;
            int[][] at = rows(l.size(), rows);
            for (int i = 0; i < at.length; i++) subject(l.get(i), width / 2 + at[i][0], area + at[i][1], tag);
            if (!tag.main.isEmpty()) { ResourceLocation m = PonderIndex.subjectOf(tag.main); if (m != null) subject(m, width / 2 + 130, (int) (.15 * height) - 11, tag); }
        }
        @Override
        public void drawScreen(int mx, int my, float partial) {
            drawDefaultBackground();
            GlStateManager.disableDepth();
            GlStateManager.pushMatrix();
            GlStateManager.translate(width / 2 - 120, (int) (height * .15) - 40, 0);
            PonderDraw.streak(0, 55, 36, 35, 240);
            PonderDraw.box(21, 21, 30, 30, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
            PonderDraw.text(fontRenderer, tr("pondering_tag"), 59, 25, PonderDraw.DARKER);
            PonderDraw.text(fontRenderer, tag.title(), 59, 39, PonderDraw.TEXT);
            GlStateManager.translate(23, 23, 10);
            GlStateManager.scale(1.66f, 1.66f, 1);
            tag.draw(0, 0);
            GlStateManager.popMatrix();
            int w = (int) (width * .45), x = (width - w) / 2, y = area - 10 + Math.max(tall, 48), h = fontRenderer.getWordWrappedHeight(tag.description(), w);
            PonderDraw.box(x - 3, y - 3, w + 6, h + 6, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
            PonderDraw.split(fontRenderer, tag.description(), x, y, w, PonderDraw.TEXT);
            String s = tr("associated");
            int n = fontRenderer.getStringWidth(s);
            PonderDraw.streak(0, width / 2, area, tall + 10, wide / 2 + 75);
            PonderDraw.streak(180, width / 2, area, tall + 10, wide / 2 + 75);
            PonderDraw.box(width / 2 - n / 2 - 5, area - tall / 2 - 21, n + 10, 10, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
            PonderDraw.centered(fontRenderer, s, width / 2, area - tall / 2 - 20, PonderDraw.TEXT);
            widgets(mx, my, partial);
            for (Button b : buttons) if (!b.item.isEmpty() && b.hint == null && b.over(mx, my)) tooltip(b.item, mx, my);
        }
    }

    /** all groups */
    static final class Index extends PonderScreen {
        Index(@Nullable GuiScreen before) { super(before); }
        private final Map<String, int[]> mods = new LinkedHashMap<>();
        @Override
        public void initGui() {
            super.initGui();
            mods.clear();
            Map<String, List<PonderTag>> l = new TreeMap<>();
            for (PonderTag t : PonderIndex.listed()) l.computeIfAbsent(t.id.getNamespace(), k -> new ArrayList<>()).add(t);
            int y = 140;
            for (Map.Entry<String, List<PonderTag>> e : l.entrySet()) {
                int n = e.getValue().size(), rows = Math.max(1, (n * 36 + width - 80) / Math.max(36, width - 80));
                int[][] at = rows(n, rows);
                int middle = y + rows * 18;
                for (int i = 0; i < n; i++) { PonderTag t = e.getValue().get(i); new Button(width / 2 + at[i][0], middle + at[i][1], null, () -> open(new Tag(t, this))).tag = t; }
                net.minecraftforge.fml.common.ModContainer c = net.minecraftforge.fml.common.Loader.instance().getIndexedModList().get(e.getKey());
                mods.put(c == null ? e.getKey() : c.getName(), new int[]{y, rows, wide(n, rows)});
                y += rows * 36 + 32;
            }
        }
        @Override
        public void drawScreen(int mx, int my, float partial) {
            drawDefaultBackground();
            GlStateManager.disableDepth();
            int x = width / 2 - 120;
            PonderDraw.box(x, 30, 30, 30, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
            mc.getTextureManager().bindTexture(PonderDraw.LOGO);
            GlStateManager.enableBlend();
            drawModalRectWithCustomSizedTexture(x - 1, 29, 0, 0, 32, 32, 32, 32);
            PonderDraw.streak(0, x + 34, 45, 36, 280);
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + 34, 27, 0);
            GlStateManager.scale(2, 2, 2);
            PonderDraw.text(fontRenderer, tr("welcome"), 3, 5, PonderDraw.TEXT);
            GlStateManager.popMatrix();
            String d = tr("index_description");
            int w = Math.min(width / 2, fontRenderer.getStringWidth(d) + 2), h = fontRenderer.getWordWrappedHeight(d, w);
            PonderDraw.box(width / 2 - w / 2 - 3, 77, w + 6, h + 5, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
            PonderDraw.split(fontRenderer, d, width / 2 - w / 2, 80, w, PonderDraw.TEXT);
            mods.forEach((k, a) -> {
                String s = tr("categories", k);
                int n = fontRenderer.getStringWidth(s), m = a[0] + a[1] * 18, tall = a[1] * 36 - 2;
                PonderDraw.streak(0, width / 2, m, tall, a[2] / 2 + 60);
                PonderDraw.streak(180, width / 2, m, tall, a[2] / 2 + 60);
                PonderDraw.box(width / 2 - n / 2 - 3, a[0] - 17, n + 6, 10, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
                PonderDraw.centered(fontRenderer, s, width / 2, a[0] - 16, PonderDraw.TEXT);
            });
            widgets(mx, my, partial);
            for (Button b : buttons) if (b.tag != null && b.over(mx, my)) {
                List<String> l = new ArrayList<>();
                l.add(b.tag.title());
                for (String s : fontRenderer.listFormattedStringToWidth(b.tag.description(), 200)) l.add("\u00a77" + s);
                GlStateManager.pushMatrix();
                GlStateManager.translate(0, 0, 500);
                drawHoveringText(l, mx, my);
                GlStateManager.popMatrix();
                GlStateManager.disableLighting();
            }
        }
    }
}

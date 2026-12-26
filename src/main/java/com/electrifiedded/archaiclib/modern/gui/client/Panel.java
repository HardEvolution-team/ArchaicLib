/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.gui.client;

import com.electrifiedded.archaiclib.modern.filter.client.GuiFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** The parts of a screen in Create's manner: fields that are turned with the wheel, texts, buttons with pictures. Used by {@link PanelGui} and {@link PanelMenuGui}. */
public final class Panel {
    public static final int CONFIRM = 16, TRASH = 1;
    public int left, top;
    private final Minecraft mc = Minecraft.getMinecraft();
    public final List<Spot> spots = new ArrayList<>();

    public static String tr(String k, Object... a) { return I18n.format("create." + k, a); }
    public static String head(String s) { return TextFormatting.BLUE + s; }
    public static String soft(String s) { return TextFormatting.GRAY + s; }
    public static String hint(String k) { return TextFormatting.DARK_GRAY.toString() + TextFormatting.ITALIC + tr(k); }

    /** a place of the screen, relative to its corner */
    public class Spot {
        public int x, y, w, h;
        public boolean shown = true;
        @Nullable public Supplier<List<String>> tip;
        Spot(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }
        public boolean over(int mx, int my) { return shown && mx >= left + x && my >= top + y && mx < left + x + w && my < top + y + h; }
        protected void draw(int mx, int my) {}
        protected boolean press(int mx, int my, int b) { return false; }
        protected boolean wheel(int d) { return false; }
        protected boolean key(char c, int k) { return false; }
        protected void tick() {}
        protected List<String> lines() { return tip == null ? Collections.emptyList() : tip.get(); }
        public Spot tip(String... l) { tip = () -> Arrays.asList(l); return this; }
        public Spot tips(Supplier<List<String>> l) { tip = l; return this; }
    }
    public <T extends Spot> T add(T s) { spots.add(s); return s; }

    /** only a tooltip and a click */
    public Spot area(int x, int y, int w, int h, @Nullable IntConsumer click) {
        return add(new Spot(x, y, w, h) { @Override protected boolean press(int mx, int my, int b) { if (click == null) return false; ping(); click.accept(b); return true; } });
    }
    public Spot item(int x, int y, Supplier<ItemStack> s) {
        return add(new Spot(x, y, 16, 16) { @Override protected void draw(int mx, int my) { stack(s.get(), left + x, top + y); } });
    }
    public void stack(ItemStack s, int x, int y) {
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(s, x, y);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.color(1, 1, 1, 1);
    }
    private void ping() { mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.getMasterRecord(net.minecraft.init.SoundEvents.UI_BUTTON_CLICK, 1)); }

    /** one of several numbers or texts; left click and wheel go on, right click back */
    public final class Dial extends Spot {
        public int min, max, step = 1, big = 10, value;
        public IntFunction<String> text;
        public String title = "";
        /** shows all of them in the tooltip */
        public boolean list;
        /** the wheel goes the other way */
        public boolean down;
        public IntConsumer changed = i -> {};
        public int tx = 5, ty = 4, color = 0xFFFFFF;
        /** null = the text is drawn as it is */
        @Nullable public Supplier<List<String>> more;
        Dial(int x, int y, int w, int h, int min, int max, int value, IntFunction<String> text) { super(x, y, w, h); this.min = min; this.max = max; this.value = Math.max(min, Math.min(max, value)); this.text = text; }
        public Dial titled(String t) { title = t; return this; }
        public Dial calling(IntConsumer c) { changed = c; return this; }
        public Dial at(int tx, int ty) { this.tx = tx; this.ty = ty; return this; }
        public void set(int v) { v = Math.max(min, Math.min(max, v)); if (v != value) { value = v; changed.accept(v); } }
        private void by(int d) { set(value + d * (GuiScreen.isShiftKeyDown() ? big : step)); }
        @Override protected boolean press(int mx, int my, int b) { if (min == max) return false; ping(); if (list && value == max && b == 0) set(min); else by(b == 1 ? -1 : 1); return true; }
        @Override protected boolean wheel(int d) { if (min != max) by(list || down ? -d : d); return true; }
        @Override protected void draw(int mx, int my) { if (tx > -100) mc.fontRenderer.drawStringWithShadow(cut(text.apply(value), w - tx), left + x + tx, top + y + ty, color); }
        @Override
        protected List<String> lines() {
            List<String> l = new ArrayList<>();
            if (!title.isEmpty()) l.add(head(title));
            if (list) for (int i = Math.max(min, Math.min(value - 6, max - 12)); i <= Math.min(max, Math.max(min + 12, value + 6)); i++) l.add(i == value ? TextFormatting.WHITE + "-> " + text.apply(i) : soft("> " + text.apply(i)));
            if (more != null) l.addAll(more.get());
            if (min != max) l.add(hint(list ? "gui.scrollInput.scrollToSelect" : "gui.scrollInput.scrollToModify"));
            if (!list && min != max && big != step) l.add(hint("gui.scrollInput.shiftScrollsFaster"));
            return l;
        }
    }
    public Dial number(int x, int y, int w, int h, int min, int max, int value, IntFunction<String> text) { return add(new Dial(x, y, w, h, min, max, value, text)); }
    public Dial choice(int x, int y, int w, int h, List<String> of, int value) { Dial d = add(new Dial(x, y, w, h, 0, Math.max(0, of.size() - 1), value, i -> i < of.size() ? of.get(i) : "")); d.list = true; d.big = 1; return d; }
    private String cut(String s, int most) { return mc.fontRenderer.getStringWidth(s) <= most ? s : mc.fontRenderer.trimStringToWidth(s, most - 6) + "..."; }

    public final class Text extends Spot {
        public final GuiTextField field;
        /** where the text begins */
        public int dx, dy;
        public Consumer<String> changed = s -> {};
        Text(int x, int y, int w, int h, int dx, int dy, int most, String s) {
            super(x, y, w, h);
            this.dx = dx; this.dy = dy;
            field = new GuiTextField(0, mc.fontRenderer, 0, 0, w - dx * 2, 10);
            field.setEnableBackgroundDrawing(false);
            field.setMaxStringLength(most);
            field.setText(s);
        }
        public Text calling(Consumer<String> c) { changed = c; return this; }
        public String value() { return field.getText(); }
        private void place() { field.x = left + x + dx; field.y = top + y + dy; }
        @Override protected void draw(int mx, int my) { place(); field.drawTextBox(); }
        @Override protected boolean press(int mx, int my, int b) { place(); if (b == 1) field.setText(""); if (b == 1) changed.accept(""); field.setFocused(true); field.mouseClicked(mx, field.y + 1, b); return true; }
        @Override protected boolean key(char c, int k) { if (!shown || !field.isFocused()) return false; String was = value(); boolean r = field.textboxKeyTyped(c, k); if (!was.equals(value())) changed.accept(value()); return r || k != Keyboard.KEY_ESCAPE && k != Keyboard.KEY_TAB; }
        @Override protected void tick() { field.updateCursorCounter(); }
    }
    public Text text(int x, int y, int w, int h, int dx, int dy, int most, String s) { return add(new Text(x, y, w, h, dx, dy, most, s)); }

    /** 18 x 18 with a picture of the icon sheet */
    public final class Icon extends Spot {
        public int icon;
        public boolean enabled = true, lit;
        private final IntConsumer click;
        Icon(int x, int y, int icon, IntConsumer click) { super(x, y, 18, 18); this.icon = icon; this.click = click; }
        @Override protected boolean press(int mx, int my, int b) { if (!enabled) return false; ping(); click.accept(b); return true; }
        @Override
        protected void draw(int mx, int my) {
            GuiFilter.Icon g = new GuiFilter.Icon(0, left + x, top + y, icon, null);
            g.enabled = enabled && !lit;
            g.drawButton(mc, mx, my, 0);
            GlStateManager.color(1, 1, 1, 1);
        }
    }
    public Icon icon(int x, int y, int icon, Runnable click) { return add(new Icon(x, y, icon, b -> click.run())); }
    public Icon iconB(int x, int y, int icon, IntConsumer click) { return add(new Icon(x, y, icon, click)); }

    // ---- called by the screen ----

    public void clear() { spots.clear(); }
    public void draw(int mx, int my) { for (Spot s : new ArrayList<>(spots)) if (s.shown) { GlStateManager.color(1, 1, 1, 1); s.draw(mx, my); } }
    @Nullable public Spot at(int mx, int my) { Spot r = null; for (Spot s : spots) if (s.over(mx, my)) r = s; return r; }
    public List<String> tooltip(int mx, int my) { for (int i = spots.size() - 1; i >= 0; i--) if (spots.get(i).over(mx, my)) { List<String> l = spots.get(i).lines(); if (!l.isEmpty()) return l; } return Collections.emptyList(); }
    public boolean press(int mx, int my, int b) {
        for (Spot s : spots) if (s instanceof Text) ((Text) s).field.setFocused(false);
        for (int i = spots.size() - 1; i >= 0; i--) if (i < spots.size() && spots.get(i).over(mx, my) && spots.get(i).press(mx, my, b)) return true;
        return false;
    }
    public boolean wheel(int mx, int my, int d) { for (int i = spots.size() - 1; i >= 0; i--) if (spots.get(i).over(mx, my) && spots.get(i).wheel(d)) return true; return false; }
    public boolean key(char c, int k) { for (Spot s : new ArrayList<>(spots)) if (s.key(c, k)) return true; return false; }
    public void tick() { for (Spot s : new ArrayList<>(spots)) s.tick(); }
    public boolean typing() { for (Spot s : spots) if (s instanceof Text && s.shown && ((Text) s).field.isFocused()) return true; return false; }

    public void sheet(ResourceLocation tex, int x, int y, int u, int v, int w, int h) { mc.getTextureManager().bindTexture(tex); GlStateManager.color(1, 1, 1, 1); GlStateManager.enableBlend(); Gui.drawModalRectWithCustomSizedTexture(left + x, top + y, u, v, w, h, 256, 256); }
    public void middle(String s, int x, int y, int color) { mc.fontRenderer.drawString(s, left + x - mc.fontRenderer.getStringWidth(s) / 2, top + y, color); }
    /** a big picture of the thing beside the screen */
    public void large(ItemStack s, int x, int y, float scale) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(left + x, top + y, 0);
        GlStateManager.scale(scale, scale, 1);
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemIntoGUI(s, 0, 0);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }
}

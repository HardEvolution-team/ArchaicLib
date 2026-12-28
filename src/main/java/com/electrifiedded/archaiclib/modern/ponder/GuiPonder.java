/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.*;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.*;

/** Shows the scenes of one thing. */
public final class GuiPonder extends PonderScreen {
    /** longer pauses while there is something to read */
    static boolean comfy;
    final ItemStack stack;
    final ResourceLocation subject;
    private final List<PonderScene> scenes;
    private final List<PonderTag> tags;
    private final List<Lerped> tagFades = new ArrayList<>();
    private final List<Button> tagButtons = new ArrayList<>();
    private final Lerped fadeIn = new Lerped(0).chase(1, .1f), lazy = new Lerped(0), flash = new Lerped(0).chase(0, .1f), nextUp = new Lerped(0).chase(0, .4f), progress = new Lerped(0);
    private int index, flashIn, nextIn, cooling, wait;
    private boolean identify;
    private float stoppedAt;
    @Nullable private ItemStack hovered;
    private Button left, right, scan, replay, slow;

    @Nullable
    public static GuiPonder of(ResourceLocation subject, @Nullable GuiScreen before) { return of(subject, before, null); }
    @Nullable
    static GuiPonder of(ResourceLocation subject, @Nullable GuiScreen before, @Nullable PonderTag from) {
        if (Minecraft.getMinecraft().world == null) return null;
        List<PonderScene> l = PonderIndex.compile(subject);
        return l.isEmpty() ? null : new GuiPonder(subject, l, before, from);
    }
    private GuiPonder(ResourceLocation subject, List<PonderScene> l, @Nullable GuiScreen before, @Nullable PonderTag from) {
        super(before);
        this.subject = subject;
        stack = PonderIndex.stack(subject);
        scenes = l;
        tags = PonderIndex.tagsOf(subject);
        for (int i = 0; i < tags.size(); i++) tagFades.add(new Lerped(0, .1f).chase(0, .05f));
        if (from != null) for (int i = 0; i < l.size(); i++) if (l.get(i).tags.contains(from.id)) { index = i; lazy.start(i); break; }
    }

    @Override
    public void initGui() {
        super.initGui();
        tagButtons.clear();
        for (int i = 0; i < tags.size(); i++) { PonderTag t = tags.get(i); Button b = new Button(31, 81 + i * 30, null, () -> open(new Tag(t, this))); b.tag = t; tagButtons.add(b); }
        GameSettings g = mc.gameSettings;
        int x = (width - 20) / 2 - 86, y = height - 51;
        scan = new Button(x, y, PonderDraw.Icons.IDENTIFY, () -> { identify = !identify; stoppedAt = mc.getRenderPartialTicks(); if (!identify) active().deselect(); }).key(g.keyBindDrop).hint(tr("identify"));
        slow = new Button(width - 51, y, PonderDraw.Icons.SLOW, () -> comfy = !comfy).hint(tr("slow_text"));
        left = new Button(x += 58, y, PonderDraw.Icons.LEFT, () -> scroll(false)).key(g.keyBindLeft).hint(tr("previous"));
        new Button(x += 28, y, PonderDraw.Icons.CLOSE, () -> { closed(); mc.displayGuiScreen(null); }).key(g.keyBindInventory).hint(tr("close"));
        right = new Button(x += 28, y, PonderDraw.Icons.RIGHT, () -> scroll(true)).key(g.keyBindRight).hint(tr("next"));
        replay = new Button(x + 58, y, PonderDraw.Icons.REPLAY, this::replay).key(g.keyBindBack).hint(tr("replay"));
    }
    @Override void closed() { for (PonderScene s : scenes) s.delete(); }

    private PonderScene active() { return scenes.get(index); }
    private void replay() { identify = false; active().begin(); }
    private void scroll(boolean on) {
        int to = MathHelper.clamp(index + (on ? 1 : -1), 0, scenes.size() - 1);
        if (to == index) return;
        active().fadeOut();
        index = to;
        active().begin();
        lazy.chase(index, 1 / 4f);
        identify = false;
    }
    private void seek(int t) {
        if (active().currentTime() > t) replay();
        active().seekToTime(t);
        if (t != 0) cooling = 15;
    }
    /** for tests */
    public void show(int scene, int time) { while (index < scene && index < scenes.size() - 1) scroll(true); lazy.start(index); seek(time < 0 ? -time * active().totalTime() / 100 : time); }
    public int count() { return scenes.size(); }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (cooling > 0) cooling--;
        lazy.tick(); fadeIn.tick(); flash.tick(); nextUp.tick();
        for (Lerped l : tagFades) l.tick();
        PonderScene s = active();
        if (wait > 0) wait--;
        else {
            if (!identify) {
                if (cooling == 0) s.tick();
                int o = other();
                if (o >= 0) scenes.get(o).tick();
            }
            boolean[] reads = {false};
            if (comfy) s.forEach(TextWindowElement.class, t -> reads[0] |= t.isVisible());
            wait = reads[0] ? 2 : 0;
        }
        progress.chase(s.progress(), .5f);
        progress.tick();
        if (s.currentTime() == s.totalTime() - 1) { flashIn = 30; nextIn = 50; }
        if (flashIn > 0 && --flashIn == 0) flash.start(1).chase(0, .1f);
        if (nextIn > 0 && --nextIn == 0) nextUp.aim(1);
        if (!s.finished) nextUp.aim(0);
        hovered = identify ? s.identify(cursorX(), cursorY()) : null;
    }
    /** the scene that slides away */
    private int other() { float l = lazy.get(); int o = l < index ? index - 1 : index + 1; return Math.abs(l - index) > 1 / 512f && o >= 0 && o < scenes.size() ? o : -1; }

    // ---- drawing ----

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        if (identify) partial = stoppedAt;
        else if (wait > 0 || comfy && cooling == 0 && reading()) partial = Math.min(1, (2 - wait + partial) / 3);
        if (cooling > 0) partial = 0;
        float real = identify ? stoppedAt : mc.getRenderPartialTicks();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        scene(index, partial);
        int o = other();
        if (o >= 0) scene(o, partial);
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        float fade = fadeIn.get(real), l = lazy.get(real), diff = Math.abs(l - index);
        head(fade, l - index);
        if (!identify) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(0, 0, 100);
            active().overlay(this, partial);
            if (o >= 0) scenes.get(o).overlay(this, partial);
            GlStateManager.popMatrix();
        }
        for (Button b : buttons) b.fade = fade;
        if (index == 0 || index == 1 && l < index) left.fade = Math.min(fade, l);
        if (index == scenes.size() - 1 || index == scenes.size() - 2 && l > index) right.fade = Math.min(fade, scenes.size() - l - 1);
        scan.flash = identify;
        slow.flash = comfy;
        right.flash = active().finished;
        int m = width / 2, y = height - 51;
        PonderDraw.arrow(m - 20, y, 20, 20, 5, 0x40aa9999, 0x20aa9999);
        PonderDraw.arrow(m + 20, y, -20, 20, -5, 0x40aa9999, 0x20aa9999);
        PonderDraw.arrow(m - 90, y, 70, 20, 5, 0x40aa9999, 0x10aa9999);
        PonderDraw.arrow(m + 90, y, -70, 20, -5, 0x40aa9999, 0x10aa9999);
        bar(mx, my, real);
        for (int i = 0; i < tagButtons.size(); i++) {
            Button b = tagButtons.get(i);
            PonderTag t = tags.get(i);
            b.flash = active().tags.contains(PonderTag.ALL) || active().tags.contains(t.id);
            tagFades.get(i).aim(b.over(mx, my) ? 1 : 0);
            int w = (int) (200 * tagFades.get(i).get(real));
            if (w < 2) continue;
            GlStateManager.pushMatrix();
            GlStateManager.translate(b.x + 24, b.y - 2, 800);
            PonderDraw.streak(0, 0, 12, 26, w);
            PonderDraw.text(fontRenderer, fontRenderer.trimStringToWidth(t.title(), Math.max(0, w - 3)), 3, 8, PonderDraw.ACCENT);
            GlStateManager.popMatrix();
        }
        widgets(mx, my, real);
        next(real);
        boolean over = false;
        for (Button b : buttons) over |= b.over(mx, my);
        if (identify && !over && my < height - 80) {
            if (hovered == null || hovered.isEmpty()) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(0, 0, 500);
                List<String> t = new ArrayList<>();
                for (String s : tr("identify_mode", mc.gameSettings.keyBindDrop.getDisplayName()).replace("\\n", "\n").split("\n")) t.add("\u00a77" + s);
                drawHoveringText(t, mx, my);
                GlStateManager.popMatrix();
                GlStateManager.disableLighting();
            } else tooltip(hovered, mx, my);
        }
        GlStateManager.enableDepth();
        GlStateManager.color(1, 1, 1, 1);
    }
    private boolean reading() { boolean[] r = {false}; active().forEach(TextWindowElement.class, t -> r[0] |= t.isVisible()); return r[0]; }

    private void scene(int i, float partial) {
        PonderScene s = scenes.get(i);
        double diff = i - lazy.get(mc.getRenderPartialTicks()), slide = (200 + 400 * diff * diff) * diff;
        // the screen shows only what lies between -1000 and 1000
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0, width, height, 0, 1000, 5000);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 0, -1000);
        s.onScreen(width, height, slide);
        try {
            s.draw(partial);
            if (!s.noShadow) shadow(s, partial);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        }
    }
    private void shadow(PonderScene s, float partial) {
        float f = flash.get(partial) * .9f, a = f;
        f *= f; f = f * 2 - 1; f *= f; f = 1 - f;
        GlStateManager.enableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.translate(s.plateX, 0, s.plateZ);
        GlStateManager.scale(1, -1, 1);
        for (int i = 0; i < 4; i++) {
            GlStateManager.translate(s.plateSize, 0, 0);
            GlStateManager.pushMatrix();
            GlStateManager.translate(0, 0, -1 / 1024f);
            if (f > 0) {
                GlStateManager.pushMatrix();
                GlStateManager.scale(1, .5f + f * .75f, 1);
                PonderDraw.gradient(0, -1, -s.plateSize, 0, 0x00c6ffc9, PonderDraw.alpha(0xaac6ffc9, a));
                GlStateManager.popMatrix();
            }
            GlStateManager.translate(0, 0, 2 / 1024f);
            PonderDraw.gradient(0, 0, -s.plateSize, 4, 0x66000000, 0);
            GlStateManager.popMatrix();
            GlStateManager.rotate(-90, 0, 1, 0);
        }
        GlStateManager.depthMask(true);
    }

    private void head(float fade, float diff) {
        PonderScene s = active();
        float away = Math.min(1, Math.abs(diff));
        int o = index + (int) Math.signum(diff);
        boolean turning = away >= .01f && o >= 0 && o < scenes.size();
        String title = s.title(), old = turning ? scenes.get(o).title() : title;
        int w = Math.min(180, fontRenderer.getStringWidth(title)), w2 = Math.min(180, fontRenderer.getStringWidth(old)), h = fontRenderer.getWordWrappedHeight(title, 180), h2 = fontRenderer.getWordWrappedHeight(old, 180);
        int tall = 26 + (int) (h + (h2 - h) * away), wide = 70 + (int) (w + (w2 - w) * away);
        GlStateManager.pushMatrix();
        GlStateManager.translate(55, 19, 0);
        PonderDraw.streak(0, 0, tall / 2, tall, (int) (wide * fade));
        PonderDraw.streak(180, 0, tall / 2, tall, (int) (30 * fade));
        PonderDraw.box(-34, 2, 30, 30, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
        PonderDraw.item(stack, -35, 1, 2);
        PonderDraw.text(fontRenderer, tr("pondering"), 4, 6, PonderDraw.DARKER);
        GlStateManager.translate(4, 20, 0);
        if (!turning) PonderDraw.split(fontRenderer, title, 0, 0, 180, PonderDraw.alpha(PonderDraw.TEXT, fade));
        else {
            GlStateManager.translate(0, 6, 0);
            GlStateManager.pushMatrix();
            GlStateManager.rotate(diff * 90 - Math.signum(diff) * 90, 1, 0, 0);
            PonderDraw.split(fontRenderer, old, 0, -6, 180, PonderDraw.alpha(PonderDraw.TEXT, away));
            GlStateManager.popMatrix();
            GlStateManager.rotate(diff * 90, 1, 0, 0);
            PonderDraw.split(fontRenderer, title, 0, -6, 180, PonderDraw.alpha(PonderDraw.TEXT, 1 - away));
        }
        GlStateManager.popMatrix();
    }

    private void next(float partial) {
        if (!active().finished || index + 1 >= scenes.size() || nextUp.get() <= 1 / 16f || !scenes.get(index + 1).nextUp) return;
        String a = tr("next_up"), b = scenes.get(index + 1).title();
        GlStateManager.pushMatrix();
        GlStateManager.translate(right.x + 10, right.y - 6 + nextUp.get(partial) * 5, 640);
        PonderDraw.speech(0, 0, Math.max(fontRenderer.getStringWidth(a), fontRenderer.getStringWidth(b)) + 5, 20, false, Pointing.DOWN, false);
        PonderDraw.centered(fontRenderer, a, 0, -29, PonderDraw.DARKER);
        PonderDraw.centered(fontRenderer, b, 0, -19, PonderDraw.TEXT);
        GlStateManager.popMatrix();
    }

    // ---- the line of time ----

    private int barX() { return width / 2 - 110; }
    private int barY() { return height - 27; }
    private boolean onBar(int x, int y) { return !active().keyframes().isEmpty() && x >= barX() && x < barX() + 224 && y >= barY() - 3 && y < barY() + 21; }
    /** -1 = the start, one more than there are = the end */
    private int keyframe(int x) {
        List<Integer> l = active().keyframes();
        int all = active().totalTime(), at = (int) ((x - barX()) / 224. * all), end = all - at, last = at - l.get(l.size() - 1), n = -1;
        if (end > 0 && end < last / 2) return l.size();
        for (int i = 0; i < l.size() && l.get(i) <= at; i++) n = i;
        return n;
    }
    private void bar(int mx, int my, float partial) {
        int x = barX(), y = barY();
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 0, 400);
        PonderDraw.box(x, y, 220, 1, PonderDraw.FLAT, PonderDraw.IDLE, PonderDraw.IDLE2);
        GlStateManager.translate(x - 2, y - 2, 0);
        double w = 224 * progress.get(partial);
        PonderDraw.gradient(0, 1, w, 3, 0x80aaaadd, 0x80aaaadd);
        PonderDraw.gradient(0, 3, w, 4, 0x50aaaadd, 0x50aaaadd);
        List<Integer> l = active().keyframes();
        int over = onBar(mx, my) ? keyframe(mx) : -2, all = Math.max(1, active().totalTime());
        if (over == -1) mark(0, 0, true);
        else if (over == l.size()) mark(224, all, true);
        for (int i = 0; i < l.size(); i++) mark((int) (l.get(i) / (float) all * 222), l.get(i), i == over);
        GlStateManager.popMatrix();
    }
    private void mark(int x, int t, boolean on) {
        int a = on ? 0xe0ffffff : 0x70ffffff, h = on ? 8 : 4;
        if (on) {
            PonderDraw.gradient(x, 9, x + 2, 9 + h, a, a);
            boolean later = active().currentTime() < t;
            String s = "\u00a7l" + (later ? ">" : "<");
            PonderDraw.text(fontRenderer, s, later ? x - 2 - fontRenderer.getStringWidth(s) : x + 4, 10, a);
        }
        PonderDraw.gradient(x, 0, x + 2, 1 + h, a, a);
    }

    @Override
    protected void mouseClicked(int x, int y, int n) {
        for (Button b : buttons) if (b.over(x, y)) { super.mouseClicked(x, y, n); return; }
        if (!onBar(x, y)) return;
        int k = keyframe(x);
        List<Integer> l = active().keyframes();
        seek(k == -1 ? 0 : k == l.size() ? active().totalTime() : l.get(k));
    }
    @Override
    public void handleMouseInput() throws java.io.IOException {
        int d = Mouse.getEventDWheel();
        if (d != 0) scroll(d > 0); else super.handleMouseInput();
    }
}

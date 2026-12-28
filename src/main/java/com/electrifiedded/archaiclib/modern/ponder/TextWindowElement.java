/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.*;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

public final class TextWindowElement extends PonderElement.Overlay {
    private final PonderScene scene;
    private Supplier<String> text = () -> "";
    private int y;
    @Nullable private Vec3d at;
    private boolean near;
    PonderPalette palette = PonderPalette.WHITE;

    TextWindowElement(PonderScene s) { scene = s; }

    public TextWindowElement colored(PonderPalette p) { palette = p; return this; }
    public TextWindowElement pointAt(Vec3d v) { at = v; return this; }
    public TextWindowElement independent() { return independent(0); }
    public TextWindowElement independent(int y) { this.y = y; return this; }
    /** the text itself comes from the language files under the number of this call in the scene */
    public TextWindowElement text(String english, Object... params) { text = scene.registerText(params); return this; }
    public TextWindowElement sharedText(ResourceLocation key, Object... params) { text = () -> I18n.format(key.getNamespace() + ".ponder.shared." + key.getPath(), params); return this; }
    public TextWindowElement sharedText(String key, Object... params) { return sharedText(new ResourceLocation(scene.namespace, key), params); }
    public TextWindowElement placeNearTarget() { near = true; return this; }
    public TextWindowElement attachKeyFrame() { scene.builder().addLazyKeyframe(); return this; }

    @Override
    protected void draw(PonderScene s, GuiPonder g, float partial, float fade) {
        if (fade < 1 / 16f) return;
        FontRenderer font = g.font();
        double[] p = at != null ? s.toScreen(at, partial) : new double[]{g.width / 2., (g.height - 200) / 2. + y - 8};
        boolean settled = s.settled();
        double top = settled ? (int) p[1] : p[1], d = (g.height / 2. - p[1] - 10) / 100;
        double left = g.width * (6 / 8. + (5 / 8. - 6 / 8.) * d * d);
        if (near) left = Math.min(left, p[0] + 50);
        // a point far above would push the window out of the screen
        left = MathHelper.clamp(left, 14, Math.max(14, g.width - 60));
        if (settled) left = (int) left;
        List<String> lines = font.listFormattedStringToWidth(text.get(), (int) Math.min(g.width - left, 180));
        int w = 0;
        for (String l : lines) w = Math.max(w, font.getStringWidth(l));
        int h = lines.size() * font.FONT_HEIGHT;
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, top, 400);
        PonderDraw.box(left - 10, 3, w, h - 1, PonderDraw.FLAT, 0x607a6000, 0x207a6000);
        int bright = PonderDraw.mix(palette.color | 0xff000000, 0xffffffdd, .5f);
        if (at != null) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(p[0], 0, 0);
            GlStateManager.scale((left - p[0]) * fade, 1, 1);
            PonderDraw.gradient(0, 0, 1, 1, bright, bright);
            PonderDraw.gradient(0, 1, 1, 2, 0xff494949, 0xff393939);
            GlStateManager.popMatrix();
        }
        for (int i = 0; i < lines.size(); i++) PonderDraw.text(font, lines.get(i), (float) left - 10, 3 + 9 * i, PonderDraw.alpha(bright, fade));
        GlStateManager.popMatrix();
    }
}

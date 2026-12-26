/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.display.client;

import com.electrifiedded.archaiclib.modern.display.FlapRow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;

import java.util.*;

/** Draws a {@link FlapRow}, one sign to a flap. */
public final class FlapText {
    private FlapText() {}
    private static final Map<String, String[]> CYCLES = new HashMap<>();
    /** lang key before the name of a cycle */
    public static String prefix = "create.flap_display.cycles.";
    /** also after a change of the language */
    public static void forget() { CYCLES.clear(); }
    /** the signs a part runs through */
    public static String[] cycle(String name) { return CYCLES.computeIfAbsent(name, k -> { String key = prefix + (k.equals("number") ? "numeric" : k); return I18n.hasKey(key) ? I18n.format(key).split(";") : new String[]{" "}; }); }

    public static float width(FlapRow r) { float w = 0; for (FlapRow.Part p : r.parts) w += p.width + (p.gap ? 8 : 1); return w; }

    /** from the left end; one unit = one pixel of the font */
    public static void draw(FlapRow r, int color, int line, boolean stands, float time) {
        FontRenderer f = Minecraft.getMinecraft().fontRenderer;
        float x = 0;
        int dim = 0xFF000000 | (color >> 16 & 255) * 3 / 4 << 16 | (color >> 8 & 255) * 3 / 4 << 8 | (color & 255) * 3 / 4;
        for (int n = 0; n < r.parts.size(); n++) {
            FlapRow.Part p = r.parts.get(n);
            p.signs = cycle(p.cycle);
            if (p.single) {
                String s = p.spins.length > 0 && p.spins[0] ? p.signs[((int) time / 3 + n * 13) % p.signs.length] : p.shown;
                one(f, s, x + (p.width - f.getStringWidth(s)) / 2, color);
            } else for (int i = 0; i < p.shown.length(); i++) {
                String s = p.shown.substring(i, i + 1);
                int c = color;
                if (i < p.spins.length && p.spins[i]) {
                    float cycle = (stands ? 0 : time) / (p.ticks > 5 && p.ticks < 20 ? 1.75f : 2.5f) + i * 16.83f + line * .75f, part = cycle % 1;
                    String to = p.signs[(int) cycle % p.signs.length];
                    s = stands || part <= .5f ? to.isEmpty() ? " " : to.substring(0, 1) : part > .75f ? "_" : "-";
                    c = dim;
                }
                float w = p.wide ? FlapRow.WIDE : FlapRow.MONO;
                if (!s.equals(" ")) one(f, s, x + i * w + (w - f.getStringWidth(s)) / 2, c);
            }
            x += p.width + (p.gap ? 8 : 1);
        }
    }
    private static void one(FontRenderer f, String s, float x, int color) { f.drawString(s, x, 0, color, false); }
}

/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.translation.I18n;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lines about speed and stress under the translation keys of Create, which the mod in use provides. */
@SuppressWarnings("deprecation")
public final class KineticText {
    private KineticText() {}
    public static String prefix = "create.";

    public static String tr(String key, Object... args) { return I18n.translateToLocalFormatted(prefix + key, args); }
    /** a line of the goggle tooltip; the first one leaves room for the icon */
    public static void line(List<String> l, int indent, String s) {
        StringBuilder b = new StringBuilder("    ");
        for (int i = 0; i < indent; i++) b.append(' ');
        l.add(b.append(s).toString());
    }

    public static String number(double d) {
        NumberFormat f = NumberFormat.getInstance(Locale.ROOT);
        f.setMaximumFractionDigits(2);
        return f.format(Math.abs(d) < 1e-5 ? 0 : d).replace(',', '\u00A0');
    }

    public static String su(double d) { return number(d) + tr("generic.unit.stress"); }

    static String bar(int filled) {
        StringBuilder b = new StringBuilder(" ");
        for (int i = 0; i < 3; i++) b.append(i < filled ? '\u2588' : '\u2592');
        return b.append(' ').toString();
    }

    public static String speed(float rpm, boolean overstressed) {
        float a = Math.abs(rpm);
        int level = a >= KineticConfig.fastRpm ? 3 : a >= KineticConfig.mediumRpm ? 2 : a >= 1 ? 1 : 0;
        String name = new String[]{"none", "slow", "medium", "fast"}[level];
        TextFormatting c = new TextFormatting[]{TextFormatting.DARK_GRAY, TextFormatting.GREEN, TextFormatting.AQUA, TextFormatting.LIGHT_PURPLE}[level];
        return (overstressed ? "" + TextFormatting.DARK_GRAY + TextFormatting.STRIKETHROUGH : c.toString())
                + bar(level) + tr("tooltip.speedRequirement." + name) + " (" + number(a) + " " + tr("generic.unit.rpm") + ")";
    }

    private static int stressLevel(double part) { return part > 1 ? 3 : part > .75 ? 2 : part > .5 ? 1 : 0; }
    public static TextFormatting stressColor(double part) { return new TextFormatting[]{TextFormatting.GREEN, TextFormatting.YELLOW, TextFormatting.GOLD, TextFormatting.RED}[stressLevel(part)]; }
    public static String stress(double part) {
        int l = stressLevel(part);
        return stressColor(part) + bar(Math.min(l + 1, 3)) + tr("tooltip.stressImpact." + new String[]{"low", "medium", "high", "overstressed"}[l]) + " (" + (int) (part * 100) + "%)";
    }
    public static String noRotation() { return TextFormatting.DARK_GRAY + bar(0) + tr("gui.stressometer.no_rotation"); }

    /** "_word_" is highlighted; lines of about {@code width} letters */
    public static List<String> hint(String s, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        int n = 0;
        boolean lit = false;
        for (String word : s.split(" ")) {
            String plain = word.replace("_", "");
            if (n > 0 && n + plain.length() > width) { out.add(b.toString()); b.setLength(0); n = 0; }
            if (n > 0) b.append(' ');
            b.append(lit ? TextFormatting.WHITE : TextFormatting.GRAY);
            for (char c : word.toCharArray()) {
                if (c != '_') { b.append(c); continue; }
                lit = !lit;
                b.append(lit ? TextFormatting.WHITE : TextFormatting.GRAY);
            }
            n += plain.length() + 1;
        }
        if (n > 0) out.add(b.toString());
        return out;
    }
}

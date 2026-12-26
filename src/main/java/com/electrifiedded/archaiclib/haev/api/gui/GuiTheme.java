package com.electrifiedded.archaiclib.haev.api.gui;

/**
 * Colour scheme of a constructed GUI. The stock nine-patch panel and slot art are light grey, so a
 * theme simply multiplies them by a tint and supplies matching text / bar-track / accent colours —
 * one line ({@code b.theme(GuiTheme.BRICK)}) re-skins a whole window.
 *
 * <p>Colours: {@code panelTint}/{@code slotTint} are RGB multipliers (0xFFFFFF = untouched); the rest
 * are ARGB/RGB draw colours.
 */
public enum GuiTheme {
    //          panel     slot      title     text      track       accent
    VANILLA(0xFFFFFF, 0xFFFFFF, 0x404040, 0x404040, 0xFF2B2B2B, 0xFFE0A030),
    DARK(0x4A4E58, 0x8A8F9C, 0xECECEC, 0xC8CAD0, 0xFF121216, 0xFF4FC3F7),
    STEEL(0xB4C2D2, 0xD6DEE8, 0x22303E, 0x2E3A48, 0xFF18202A, 0xFF5AA0E0),
    BRONZE(0xE6BE8C, 0xF0D8B8, 0x4A2E10, 0x5A3A18, 0xFF2A1A0C, 0xFFE8962E),
    BRICK(0xDDB98E, 0xEEDCC4, 0x4A2A12, 0x5C3820, 0xFF2C1A10, 0xFFE8671A),
    QUANTUM(0x8C82C8, 0xB8B0E8, 0xF4F0FF, 0xDCD4FA, 0xFF120A28, 0xFFB070FF),
    EMERALD(0x8CC8A0, 0xC0E6CC, 0x0E3A1E, 0x184A2A, 0xFF0A2012, 0xFF3AD27A);

    public final int panelTint;
    public final int slotTint;
    public final int titleColor;
    public final int textColor;
    public final int trackColor;
    public final int accent;

    GuiTheme(int panelTint, int slotTint, int titleColor, int textColor, int trackColor, int accent) {
        this.panelTint = panelTint;
        this.slotTint = slotTint;
        this.titleColor = titleColor;
        this.textColor = textColor;
        this.trackColor = trackColor;
        this.accent = accent;
    }

    /** Next theme in declaration order (handy for "cycle theme" demo buttons). */
    public GuiTheme next() {
        GuiTheme[] v = values();
        return v[(ordinal() + 1) % v.length];
    }
}

package com.electrifiedded.archaiclib.haev.api.ree.part;

import java.util.ArrayList;
import java.util.List;

/**
 * A part's appearance as a list of coloured boxes in its LOCAL pixel frame (see {@link
 * PartGeometry}). Pure data — built by the definition from a {@link PartVisual} snapshot, drawn by
 * the client renderer. {@code glow} boxes are drawn full-bright and unshaded (LED lenses, hot
 * filaments).
 */
public final class PartModel {

    public record Box(double x0, double y0, double z0, double x1, double y1, double z1,
                      int rgb, boolean glow) {}

    private final List<Box> boxes = new ArrayList<>();

    public PartModel box(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
        boxes.add(new Box(x0, y0, z0, x1, y1, z1, rgb, false));
        return this;
    }

    public PartModel glow(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
        boxes.add(new Box(x0, y0, z0, x1, y1, z1, rgb, true));
        return this;
    }

    /**
     * A thin lead from the centre of pin cell {@code (px,0,0)} to local {@code x = toX}, at the wire
     * axis height — the same line a laid wire runs along, so wire, pin and lead read as one metal.
     */
    public PartModel lead(int px, double toX, int rgb) {
        double c = 0.5, h = 0.11;
        double a = px + 0.5, b = toX;
        return box(Math.min(a, b), c - h, c - h, Math.max(a, b), c + h, c + h, rgb);
    }

    /** A vertical lead rising from pin cell {@code (px,0,0)}'s centre up to local {@code z = toZ}. */
    public PartModel riser(int px, double toZ, int rgb) {
        double h = 0.11;
        return box(px + 0.5 - h, 0.5 - h, 0.5, px + 0.5 + h, 0.5 + h, toZ, rgb);
    }

    public List<Box> boxes() { return boxes; }

    /** Mix two RGB colours: {@code t = 0} → a, {@code t = 1} → b. */
    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** A body colour shifted by temperature: darkening/charring above ~200 °C, black when burnt. */
    public static int heatTint(int rgb, double tempC, boolean burned) {
        if (burned) return mix(rgb, 0x1A1410, 0.85);
        if (tempC < 120) return rgb;
        return mix(rgb, 0x3A2010, Math.min(0.7, (tempC - 120) / 400));
    }
}

package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import net.minecraft.util.ResourceLocation;

import java.util.function.DoubleSupplier;

/**
 * A progress/energy bar filled {@code fill} fraction in {@link Direction}. Two render modes:
 * <ul>
 *   <li><b>procedural</b> (default): a bevelled dark track with a gradient fill, gloss line and —
 *       for {@link Style#STRIPED} — animated moving stripes;</li>
 *   <li><b>textured</b>: a background frame + a foreground fill frame from a texture, exactly like
 *       the old {@code GuiPart.Bar} — pass a {@link #skinned} instance.</li>
 * </ul>
 * {@code progress} is read live at render time (0..1); the screen eases the displayed value toward
 * it so synced values that update a few times a second still animate smoothly
 * ({@link #smooth(boolean)} turns that off).
 */
public final class BarElement implements GuiElement {

    public enum Direction { UP, DOWN, LEFT, RIGHT }

    /** Look of a procedural bar. */
    public enum Style {
        /** Plain flat colour (the original look). */
        FLAT,
        /** Gradient + gloss (default). */
        GRADIENT,
        /** Gradient + animated diagonal stripes while partially filled — for "in progress" bars. */
        STRIPED
    }

    private final int x, y, w, h;
    private final int color;
    private final Direction dir;
    private final DoubleSupplier progress;
    private Style style = Style.GRADIENT;
    private boolean smooth = true;

    // Optional texture skin (null => procedural).
    private final ResourceLocation texture;
    private final int bgU, bgV, fgU, fgV, texW, texH;

    public BarElement(int x, int y, int w, int h, int color, Direction dir, DoubleSupplier progress) {
        this(x, y, w, h, color, dir, progress, null, 0, 0, 0, 0, 0, 0);
    }

    private BarElement(int x, int y, int w, int h, int color, Direction dir, DoubleSupplier progress,
                       ResourceLocation texture, int bgU, int bgV, int fgU, int fgV, int texW, int texH) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.color = color;
        this.dir = dir;
        this.progress = progress;
        this.texture = texture;
        this.bgU = bgU;
        this.bgV = bgV;
        this.fgU = fgU;
        this.fgV = fgV;
        this.texW = texW;
        this.texH = texH;
    }

    /** A textured bar: background frame at (bgU,bgV) and fill frame at (fgU,fgV), both {@code w}x{@code h}. */
    public static BarElement skinned(int x, int y, int w, int h, Direction dir, DoubleSupplier progress,
                                     ResourceLocation texture, int bgU, int bgV, int fgU, int fgV, int texW, int texH) {
        return new BarElement(x, y, w, h, 0, dir, progress, texture, bgU, bgV, fgU, fgV, texW, texH);
    }

    /** Change the procedural look (call before the GUI opens, i.e. inside {@code buildGui}). */
    public BarElement style(Style style) {
        this.style = style == null ? Style.GRADIENT : style;
        return this;
    }

    /** Enable/disable eased animation of the displayed fill (default on). */
    public BarElement smooth(boolean smooth) {
        this.smooth = smooth;
        return this;
    }

    @Override public Kind kind() { return Kind.BAR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public int color() { return color; }
    public Direction direction() { return dir; }
    public double fill() {
        double v = progress.getAsDouble();
        if (Double.isNaN(v)) return 0;
        return Math.max(0.0, Math.min(1.0, v));
    }
    public Style style() { return style; }
    public boolean smooth() { return smooth; }
    public boolean vertical() { return dir == Direction.UP || dir == Direction.DOWN; }

    public boolean textured() { return texture != null; }
    public ResourceLocation texture() { return texture; }
    public int bgU() { return bgU; }
    public int bgV() { return bgV; }
    public int fgU() { return fgU; }
    public int fgV() { return fgV; }
    public int texW() { return texW; }
    public int texH() { return texH; }
}

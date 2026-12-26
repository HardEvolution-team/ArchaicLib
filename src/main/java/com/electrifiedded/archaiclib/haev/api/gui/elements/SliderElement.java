package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;

import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

/**
 * A horizontal slider over the integer range {@code [min,max]}. Drag the knob (or click the track, or
 * scroll the wheel over it) — the value travels to the server through the container's field protocol
 * (the same one {@link IntFieldElement} uses) when the mouse is released, and is clamped there. While
 * idle the slider mirrors {@code value} (a synced supplier), so server-side changes show up instantly.
 *
 * <p>The caption is drawn centred on the track: {@code label.apply(value)}, e.g. {@code v -> "Speed: " + v + "%"}.
 */
public final class SliderElement implements GuiElement {

    private final int index, x, y, w, h, min, max;
    private final IntSupplier value;
    private final IntFunction<String> label;
    private BooleanSupplier enabled;

    public SliderElement(int index, int x, int y, int w, int h, int min, int max, IntSupplier value,
                         IntFunction<String> label) {
        this.index = index;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.min = min;
        this.max = Math.max(min, max);
        this.value = value;
        this.label = label;
    }

    /** Grey the slider out (and ignore input) while {@code enabled} is false. */
    public SliderElement enabled(BooleanSupplier enabled) { this.enabled = enabled; return this; }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    /** Index into the builder's field list (identifies the server-side setter). */
    public int index() { return index; }
    public int min() { return min; }
    public int max() { return max; }
    public int value() { return clamp(value.getAsInt()); }
    public boolean isEnabled() { return enabled == null || enabled.getAsBoolean(); }

    public String label(int v) {
        if (label == null) return String.valueOf(v);
        String s = label.apply(v);
        return s == null ? "" : s;
    }

    public int clamp(long v) {
        return (int) Math.max(min, Math.min(max, v));
    }

    /** Value under a mouse x offset (relative to the slider's left edge). */
    public int valueAt(int relX) {
        if (max == min) return min;
        double f = (relX - 3) / (double) Math.max(1, w - 6);
        return clamp(Math.round(min + f * (max - min)));
    }
}

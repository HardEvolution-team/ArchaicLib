package com.electrifiedded.archaiclib.haev.api.ree;

/**
 * The conductor rail a wire voxel or terminal belongs to. The Realistic Energy Engine runs two
 * conductor rails through the world — a positive/live rail and a negative/return rail — and current
 * only flows through a load bridged across both. Two voxels join into the same electrical node only
 * if their polarities match (a {@code POSITIVE} pixel never fuses with a {@code NEGATIVE} one, even
 * when adjacent), which is what lets several independent wires share one block.
 *
 * <p>For AC both rails still exist; "positive" is simply the reference terminal against which the
 * alternating potential is measured.
 */
public enum Polarity {
    /** Live / + rail. Rendered red. */
    POSITIVE(0xFFD32F2F),
    /** Return / - rail. Rendered black. */
    NEGATIVE(0xFF111111);

    /** ARGB tint used by the wire/socket renderer for this rail's pixels. */
    public final int color;

    Polarity(int color) {
        this.color = color;
    }

    public Polarity opposite() {
        return this == POSITIVE ? NEGATIVE : POSITIVE;
    }
}

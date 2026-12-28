/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.util.math.MathHelper;

/** A number that moves towards a target, tick by tick. */
public final class Lerped {
    private float before, value, target, speed;
    private final float limit;
    private boolean chases;
    public Lerped(float v) { this(v, Float.MAX_VALUE); }
    /** @param limit the most it changes in one tick */
    public Lerped(float v, float limit) { start(v); this.limit = limit; }
    public Lerped start(float v) { before = value = target = v; return this; }
    public void set(float v) { before = value; value = v; }
    public Lerped chase(float to, float s) { target = to; speed = s; chases = true; return this; }
    public void aim(float to) { target = to; }
    public void tick() {
        before = value;
        if (!chases) return;
        value = Math.abs(target - value) < 1e-4f ? target : value + MathHelper.clamp((target - value) * speed, -limit, limit);
    }
    public float get() { return value; }
    public float get(float partial) { return before + (value - before) * partial; }
    public float target() { return target; }
    public boolean settled() { return before == value && (!chases || value == target); }
}

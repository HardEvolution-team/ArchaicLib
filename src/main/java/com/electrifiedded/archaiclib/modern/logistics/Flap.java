/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

/** A curtain of rubber strips that swings when something passes. Client side; {@code modern.client.FlapCurtain} draws it. */
public final class Flap {
    /** -1 = pushed in, 1 = pushed out */
    private float value = .25f, prev = .25f;

    public void push(boolean inward) { value = prev = inward ? -1 : 1; }
    public void tick() {
        prev = value;
        value *= .95f;
        if (Math.abs(value) < 1e-3f) value = 0;
    }
    public float at(float partial) { return prev + (value - prev) * partial; }
}

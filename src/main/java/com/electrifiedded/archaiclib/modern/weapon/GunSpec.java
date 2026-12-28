package com.electrifiedded.archaiclib.modern.weapon;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;

/** One fire arm of a ported game. Fire delay and reload are in frames of a 60 Hz game. */
public final class GunSpec {
    public int magazine=10,reserve=100,delay=8,reload=90,pellets=1;
    public float damage=5,spread=0.01f,kick=3,explosion;
    public boolean automatic;
    public SoundEvent fire,cock,empty;
    /** BakedSkin meshes: the body and the part that goes back with each shot (may be null). */
    public ResourceLocation model,moving,texture;
    /** Way of the moving part, in model units, negative: backwards along x. */
    public float slide=-1.5f;
}

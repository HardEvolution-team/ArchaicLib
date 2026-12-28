/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

public abstract class PonderElement {
    boolean visible = true;
    public boolean isVisible() { return visible; }
    public void setVisible(boolean v) { visible = v; }
    protected void tick(PonderScene s) {}
    protected void whileSkipping(PonderScene s) {}
    protected void reset(PonderScene s) {}

    /** something in the scene that fades in and out from a side */
    public abstract static class InScene extends PonderElement {
        protected final Lerped fade = new Lerped(0);
        @javax.annotation.Nullable private net.minecraft.util.math.Vec3d from;
        public void setFade(float f) { fade.set(f); }
        public void forceApplyFade(float f) { fade.start(f); }
        public void setFadeVec(@javax.annotation.Nullable net.minecraft.util.math.Vec3d v) { from = v; }
        /** moves the matrix; @return how much of it is there */
        final float fadeIn(float partial) {
            float f = fade.get(partial);
            if (from != null) net.minecraft.client.renderer.GlStateManager.translate(from.x * (f - 1), from.y * (f - 1), from.z * (f - 1));
            return f;
        }
        public static final int TILES = 0, SOLID = 1, CLEAR = 2, LAST = 3;
        protected abstract void draw(PonderScene s, int step, float partial);
    }
    /** something flat above the scene */
    public abstract static class Overlay extends PonderElement {
        protected final Lerped fade = new Lerped(0);
        public void setFade(float f) { fade.set(f); }
        protected abstract void draw(PonderScene s, GuiPonder g, float partial, float fade);
    }
    /** lines around the blocks that a text is about */
    static final class Lines extends PonderElement {
        final Selection of;
        int color;
        Lines(Selection s) { of = s; }
        @Override protected void tick(PonderScene s) { if (visible) of.outline(s.outliner, this, color); }
    }
    /** follows an object as long as that exists */
    public static class Tracked<T> extends PonderElement {
        private final java.lang.ref.WeakReference<T> of;
        public Tracked(T t) { of = new java.lang.ref.WeakReference<>(t); }
        public void ifPresent(java.util.function.Consumer<T> fn) { T t = of.get(); if (t != null) fn.accept(t); }
    }
}

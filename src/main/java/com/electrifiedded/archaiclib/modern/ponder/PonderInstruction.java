/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.Vec3d;

import javax.annotation.Nullable;
import java.util.function.*;

/** One step of a scene. */
public abstract class PonderInstruction {
    /** nothing after it begins before it is done */
    public boolean isBlocking() { return false; }
    public void reset(PonderScene s) {}
    public abstract boolean isComplete();
    public void onScheduled(PonderScene s) {}
    public abstract void tick(PonderScene s);

    public static PonderInstruction simple(Consumer<PonderScene> fn) {
        return new PonderInstruction() {
            @Override public boolean isComplete() { return true; }
            @Override public void tick(PonderScene s) { fn.accept(s); }
        };
    }

    /** takes some time */
    public static class Ticking extends PonderInstruction {
        private final boolean blocking;
        protected final int total;
        protected int left;
        public Ticking(boolean blocking, int ticks) { this.blocking = blocking; left = total = ticks; }
        @Override public void reset(PonderScene s) { left = total; }
        protected void first(PonderScene s) {}
        @Override public void onScheduled(PonderScene s) { if (blocking) s.addToSceneTime(total); }
        @Override public void tick(PonderScene s) { if (left == total) first(s); if (left > 0) left--; }
        @Override public boolean isComplete() { return left == 0; }
        @Override public boolean isBlocking() { return blocking; }
    }

    static Ticking each(int ticks, Consumer<PonderScene> fn) { return new Ticking(false, ticks) { @Override public void tick(PonderScene s) { super.tick(s); fn.accept(s); } }; }

    /** from where it is to where it is plus something */
    static final class Animate<T extends PonderElement> extends Ticking {
        private final ElementLink<T> link;
        private final Vec3d way;
        private final BiConsumer<T, Vec3d> set;
        private final Function<T, Vec3d> get;
        @Nullable private T element;
        private Vec3d target;
        Animate(ElementLink<T> link, Vec3d way, int ticks, BiConsumer<T, Vec3d> set, Function<T, Vec3d> get) { super(false, ticks); this.link = link; this.way = way; this.set = set; this.get = get; }
        @Override protected void first(PonderScene s) { element = s.resolve(link); if (element != null) target = get.apply(element).add(way); }
        @Override
        public void tick(PonderScene s) {
            super.tick(s);
            if (element == null) return;
            if (left == 0) { set.accept(element, target); set.accept(element, target); }
            else set.accept(element, get.apply(element).add(way.scale(1. / total)));
        }
    }

    static class FadeIn<T extends PonderElement.InScene> extends Ticking {
        @Nullable private final EnumFacing from;
        protected final T element;
        @Nullable ElementLink<T> link;
        FadeIn(int ticks, @Nullable EnumFacing from, T e) { super(false, ticks); this.from = from; element = e; }
        @Override
        protected void first(PonderScene s) {
            s.addElement(element);
            element.setVisible(true);
            element.setFade(0);
            element.setFadeVec(side(from));
            if (link != null) s.linkElement(element, link);
        }
        @Override
        public void tick(PonderScene s) {
            super.tick(s);
            float f = total == 0 ? 0 : left / (float) total;
            element.setFade(1 - f * f);
            if (left == 0) element.forceApplyFade(1);
        }
    }
    static Vec3d side(@Nullable EnumFacing f) { return f == null ? Vec3d.ZERO : new Vec3d(f.getDirectionVec()).scale(.5); }

    static final class ShowSection extends FadeIn<WorldSectionElement> {
        private final Selection selection;
        @Nullable private final Supplier<WorldSectionElement> onto;
        ShowSection(int ticks, EnumFacing from, Selection s, @Nullable Supplier<WorldSectionElement> onto) { super(ticks, from, new WorldSectionElement(s)); selection = s; this.onto = onto; }
        @Override
        protected void first(PonderScene s) {
            super.first(s);
            WorldSectionElement o = onto == null ? null : onto.get();
            if (o != null) element.setAnimatedOffset(o.getAnimatedOffset(), true);
            element.set(selection);
        }
        @Override
        public void tick(PonderScene s) {
            super.tick(s);
            WorldSectionElement o = left > 0 || onto == null ? null : onto.get();
            if (o != null) element.mergeOnto(o);
        }
    }

    static final class FadeOut<T extends PonderElement.InScene> extends Ticking {
        @Nullable private final EnumFacing to;
        private final ElementLink<T> link;
        @Nullable private T element;
        FadeOut(int ticks, @Nullable EnumFacing to, ElementLink<T> link) { super(false, ticks); this.to = to == null ? null : to.getOpposite(); this.link = link; }
        @Override
        protected void first(PonderScene s) {
            element = s.resolve(link);
            if (element == null) return;
            element.setVisible(true);
            element.setFade(1);
            element.setFadeVec(side(to));
        }
        @Override
        public void tick(PonderScene s) {
            super.tick(s);
            if (element == null) return;
            float f = 1 - left / (float) total;
            element.setFade(1 - f * f);
            if (left == 0) { element.setVisible(false); element.setFade(0); }
        }
    }

    static final class HideAll extends Ticking {
        HideAll(int ticks) { super(false, ticks); }
        @Override
        protected void first(PonderScene s) {
            s.forEach(e -> {
                if (e instanceof PonderElement.InScene) { ((PonderElement.InScene) e).setFade(1); ((PonderElement.InScene) e).setFadeVec(null); }
                else if (e instanceof PonderElement.Overlay) ((PonderElement.Overlay) e).setFade(1);
                else e.setVisible(false);
            });
        }
        @Override
        public void tick(PonderScene s) {
            super.tick(s);
            float f = left / (float) total;
            s.forEach(PonderElement.InScene.class, e -> e.setFade(f * f));
            s.forEach(PonderElement.Overlay.class, e -> e.setFade(f * f));
        }
    }

    /** a window that comes and goes */
    static final class Window extends Ticking {
        private static final int FADE = 5;
        private final PonderElement.Overlay element;
        @Nullable private final PonderElement.Lines lines;
        Window(PonderElement.Overlay e, int ticks, @Nullable Selection around) { super(false, ticks + 2 * FADE); element = e; lines = around == null ? null : new PonderElement.Lines(around); }
        @Override
        protected void first(PonderScene s) {
            s.addElement(element);
            element.setVisible(true);
            element.setFade(0);
            if (lines != null) { s.addElement(lines); lines.setVisible(true); }
        }
        @Override
        public void tick(PonderScene s) {
            super.tick(s);
            if (lines != null && element instanceof TextWindowElement) lines.color = ((TextWindowElement) element).palette.color;
            int at = total - left;
            float f = at < FADE ? at / (float) FADE : left < FADE ? left / (float) FADE : 1;
            element.setFade(f * f);
            if (left > 0) return;
            element.setVisible(false);
            if (lines != null) lines.setVisible(false);
        }
    }

    static final class Keyframe extends PonderInstruction {
        private final int late;
        Keyframe(int late) { this.late = late; }
        @Override public boolean isComplete() { return true; }
        @Override public void tick(PonderScene s) {}
        @Override public void onScheduled(PonderScene s) { s.markKeyframe(late); }
    }
    static final class Finished extends PonderInstruction {
        @Override public boolean isComplete() { return true; }
        @Override public void tick(PonderScene s) { s.finished = true; }
        @Override public void onScheduled(PonderScene s) { s.stopCounting(); }
    }
}

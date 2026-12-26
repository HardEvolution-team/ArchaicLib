package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Registry of multiblock previews for JEI. Each controller that wants a 3D structure page
 * registers a {@link MultiblockShapeInfo} plus the catalyst item (its controller block). The
 * JEI plugin iterates this at load and builds one preview page per entry, so previews are not
 * hardcoded to any single machine.
 *
 * <p>An entry may carry several {@link Variant}s (e.g. one per tier of an interchangeable part);
 * the preview page then shows a cycle button that switches between them. The 3D scene of a
 * variant is only built when it is first shown.
 */
public final class MultiblockPreviewRegistry {

    /** One selectable layout of a preview page. */
    public static final class Variant {
        /** Short label for the selector button (null for a single-variant entry). */
        public final String label;
        public final MultiblockShapeInfo shape;
        public final List<ItemStack> parts;

        public Variant(String label, MultiblockShapeInfo shape, List<ItemStack> parts) {
            this.label = label;
            this.shape = shape;
            this.parts = parts != null ? parts : shape.toParts();
        }
    }

    public static final class Entry {
        public final String id;
        public final ItemStack catalyst;
        /** First variant's shape / parts (kept for single-variant callers). */
        public final MultiblockShapeInfo shape;
        public final List<ItemStack> parts;
        public final List<Variant> variants;
        /** Optional shader/effect drawn over the 3D scene (client only); set via {@link #setEffect}. */
        public volatile Object effect;
        /** Optional initial camera (orbit radius in blocks, angles in degrees); NaN = automatic. */
        public volatile float zoom = Float.NaN, pitch = Float.NaN, yaw = Float.NaN;

        public Entry(String id, ItemStack catalyst, MultiblockShapeInfo shape, List<ItemStack> parts) {
            this(id, catalyst, Collections.singletonList(new Variant(null, shape, parts)));
        }

        public Entry(String id, ItemStack catalyst, List<Variant> variants) {
            this.id = id;
            this.catalyst = catalyst;
            this.variants = Collections.unmodifiableList(new ArrayList<>(variants));
            this.shape = this.variants.get(0).shape;
            this.parts = this.variants.get(0).parts;
        }
    }

    private static final List<Entry> ENTRIES = new ArrayList<>();

    private MultiblockPreviewRegistry() {}

    public static void register(String id, ItemStack catalyst, MultiblockShapeInfo shape, List<ItemStack> parts) {
        if (shape == null) return;
        put(new Entry(id, catalyst, shape, parts));
    }

    /**
     * Register a page with several selectable variants (e.g. one per coil tier). The page shows a
     * cycle button labelled with the current variant's {@link Variant#label}.
     */
    public static void registerVariants(String id, ItemStack catalyst, List<Variant> variants) {
        if (variants == null || variants.isEmpty()) return;
        put(new Entry(id, catalyst, variants));
    }

    private static void put(Entry e) {
        // Replace an existing entry with the same id (idempotent re-register).
        ENTRIES.removeIf(old -> old.id.equals(e.id));
        ENTRIES.add(e);
    }

    /**
     * Attach a client-side {@code ScenePostEffect} to an already registered preview. Typed as
     * {@code Object} here so common code never loads client classes; the JEI plugin casts it.
     */
    public static void setEffect(String id, Object effect) {
        for (Entry e : ENTRIES) {
            if (e.id.equals(id)) e.effect = effect;
        }
    }

    /**
     * Initial camera for a preview: orbit {@code zoom} blocks from the centre, {@code pitchDeg}
     * around the vertical axis and {@code yawDeg} elevation. Useful for very large structures, where
     * the automatic distance is too close.
     */
    public static void setCamera(String id, float zoom, float pitchDeg, float yawDeg) {
        for (Entry e : ENTRIES) {
            if (e.id.equals(id)) {
                e.zoom = zoom;
                e.pitch = pitchDeg;
                e.yaw = yawDeg;
            }
        }
    }

    public static List<Entry> entries() {
        return ENTRIES;
    }
}

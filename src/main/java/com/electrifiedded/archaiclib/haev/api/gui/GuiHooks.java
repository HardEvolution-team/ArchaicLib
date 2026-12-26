package com.electrifiedded.archaiclib.haev.api.gui;

import java.util.List;
import java.util.function.Consumer;

/**
 * Soft links to optional mods, so the GUI code never references their classes directly. Filled in by
 * the corresponding integration (e.g. the JEI plugin sets {@link #showRecipeCategories} once the JEI
 * runtime is available); {@code null} means the mod is absent.
 */
public final class GuiHooks {

    /** Opens JEI on the given recipe category uids. Set by the JEI plugin; null without JEI. */
    public static volatile Consumer<List<String>> showRecipeCategories;

    private GuiHooks() {}

    public static boolean hasRecipeViewer() {
        return showRecipeCategories != null;
    }
}

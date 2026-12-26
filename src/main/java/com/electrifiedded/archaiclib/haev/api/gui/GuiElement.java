package com.electrifiedded.archaiclib.haev.api.gui;

/**
 * One piece of a constructed GUI. An element is pure layout data (no client-only references), so
 * the same instances are usable on both sides:
 * <ul>
 *   <li>{@link #addSlots(SlotSink)} contributes {@link net.minecraft.inventory.Slot}s to the
 *       container (server + client).</li>
 *   <li>the bounds ({@link #x()}, {@link #y()}, {@link #width()}, {@link #height()}) let the
 *       builder auto-size the window and let the screen draw the element.</li>
 *   <li>{@link #kind()} tells the screen how to render it (slot texture, energy bar, ...).</li>
 * </ul>
 * Rendering itself lives on the client side ({@code ConstructedGuiScreen}) keyed off {@link #kind()},
 * so this interface never touches {@code net.minecraft.client}.
 */
public interface GuiElement {

    enum Kind {
        /** An item slot: draws the 18x18 slot texture; the container owns the actual Slot. */
        SLOT,
        /** A fluid slot: draws the 18x18 fluid-slot texture (no container slot). */
        FLUID_SLOT,
        /** A vertical/horizontal progress or energy bar drawn procedurally. */
        BAR,
        /** A fluid tank: draws the live fluid fill + border, with a tooltip. */
        TANK,
        /** A clickable button that toggles/sends an action to the host. */
        BUTTON,
        /** A dynamic text label the screen draws each frame. */
        LABEL,
        /** A plain decorative region the screen fills in. */
        DECOR
    }

    Kind kind();

    /** X of the top-left corner, relative to the GUI's top-left (guiLeft). */
    int x();

    /** Y of the top-left corner, relative to the GUI's top-left (guiTop). */
    int y();

    int width();

    int height();

    /** Contribute container slots. Default: no slots (bars, decor). */
    default void addSlots(SlotSink sink) {}
}

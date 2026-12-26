package com.electrifiedded.archaiclib.haev.api.gui;

import net.minecraft.entity.player.EntityPlayer;

/**
 * Optional add-on to {@link IGuiHost} for tiles whose GUI shows live-changing values (energy,
 * progress, fluid amounts) or has buttons. Mirrors vanilla {@code IInventory}'s field mechanism:
 * the framework syncs {@link #getSyncField}s server&rarr;client every tick via window properties and
 * feeds them back through {@link #setSyncField} on the CLIENT tile — so client-side element
 * suppliers (bars, tanks) that read the tile just reflect the synced data with no per-element wiring.
 *
 * <p>ponytail: values travel as window properties (16-bit like the rest of this mod's GUIs). A value
 * bigger than a short must be pre-scaled by the host (e.g. energy in kEU) — same limit the existing
 * quarry/hatch GUIs already work within.
 */
public interface ISyncedGuiHost extends IGuiHost {

    /** Number of synced fields. */
    int getSyncFieldCount();

    /** Read field {@code id} on the server for sending. */
    int getSyncField(int id);

    /** Apply a received field {@code id} on the client tile. */
    void setSyncField(int id, int value);

    /** Handle a button press (from a {@link com.electrifiedded.archaiclib.haev.api.gui.elements.ButtonElement}). Server side. */
    default void onButton(int id, EntityPlayer player) {}
}

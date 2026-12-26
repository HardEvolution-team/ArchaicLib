package com.electrifiedded.archaiclib.haev.api.gui;

import net.minecraft.inventory.Slot;

/**
 * Callback an element uses to hand its {@link Slot}s to the container being built.
 * {@code playerSlot} flags player-inventory slots so the generic container can route
 * shift-clicks between machine and player regions.
 */
public interface SlotSink {
    void add(Slot slot, boolean playerSlot);
}

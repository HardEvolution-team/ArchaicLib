package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import com.electrifiedded.archaiclib.haev.api.gui.SlotSink;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;

/**
 * The player's hotbar (1 row x 9). Slots 0..8 of {@link InventoryPlayer}.
 * Cells are on an 18px grid from ({@code x},{@code y}); item positions are {@code +1,+1}.
 */
public final class HotbarElement implements GuiElement {

    private final InventoryPlayer inv;
    private final int x, y;

    public HotbarElement(InventoryPlayer inv, int x, int y) {
        this.inv = inv;
        this.x = x;
        this.y = y;
    }

    @Override public Kind kind() { return Kind.SLOT; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return 9 * 18; }
    @Override public int height() { return 18; }

    @Override
    public void addSlots(SlotSink sink) {
        for (int col = 0; col < 9; col++) {
            sink.add(new Slot(inv, col, x + 1 + col * 18, y + 1), true);
        }
    }
}

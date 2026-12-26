package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import com.electrifiedded.archaiclib.haev.api.gui.SlotSink;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The player's four armor slots in a row (helmet, chestplate, leggings, boots), so charging
 * machines can top up worn electric armor. Each slot only takes the matching armor piece and shows
 * the vanilla "empty armor" silhouette while empty. Item cells on an 18px grid from ({@code x},{@code y}).
 */
public final class ArmorSlotsElement implements GuiElement {

    private static final EntityEquipmentSlot[] ORDER = {
            EntityEquipmentSlot.HEAD, EntityEquipmentSlot.CHEST, EntityEquipmentSlot.LEGS, EntityEquipmentSlot.FEET
    };

    private final InventoryPlayer inv;
    private final int x, y;

    public ArmorSlotsElement(InventoryPlayer inv, int x, int y) {
        this.inv = inv;
        this.x = x;
        this.y = y;
    }

    @Override public Kind kind() { return Kind.SLOT; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return 4 * 18; }
    @Override public int height() { return 18; }

    @Override
    public void addSlots(SlotSink sink) {
        for (int i = 0; i < 4; i++) {
            final EntityEquipmentSlot type = ORDER[i];
            final int silhouette = 3 - i; // ItemArmor.EMPTY_SLOT_NAMES is boots..helmet
            // player armor inventory indices 36..39 are boots..helmet
            sink.add(new Slot(inv, 39 - i, x + 1 + i * 18, y + 1) {
                @Override
                public int getSlotStackLimit() {
                    return 1;
                }

                @Override
                public boolean isItemValid(ItemStack stack) {
                    return !stack.isEmpty() && stack.getItem().isValidArmor(stack, type, inv.player);
                }

                @SideOnly(Side.CLIENT)
                @Override
                public String getSlotTexture() {
                    return ItemArmor.EMPTY_SLOT_NAMES[silhouette];
                }
            }, false);
        }
    }
}

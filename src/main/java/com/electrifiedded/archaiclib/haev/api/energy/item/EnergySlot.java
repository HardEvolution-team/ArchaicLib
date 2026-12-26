package com.electrifiedded.archaiclib.haev.api.energy.item;

import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;

/**
 * A container slot that only accepts HellYeah energy items, in one of two modes:
 * <ul>
 *   <li>{@link Mode#CHARGE} — accepts items that can be charged (the machine pushes energy into
 *       whatever sits here). Good for an output/charging slot.</li>
 *   <li>{@link Mode#DISCHARGE} — accepts items that can be discharged (the machine pulls energy
 *       out of whatever sits here). Good for a fuel/battery slot.</li>
 * </ul>
 *
 * <p>Use it directly in a bespoke container, or via {@link com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder}'s
 * filtered {@code slot(...)} with {@link #filter(Mode)} when using the constructor GUI API. The
 * actual per-tick energy movement is done by the tile with {@link com.electrifiedded.archaiclib.haev.api.energy.EnergyTransfer};
 * this class only governs what may be placed.
 */
public class EnergySlot extends SlotItemHandler {

    public enum Mode { CHARGE, DISCHARGE }

    private final Mode mode;

    public EnergySlot(IItemHandler handler, int index, int x, int y, Mode mode) {
        super(handler, index, x, y);
        this.mode = mode;
    }

    @Override
    public boolean isItemValid(ItemStack stack) {
        return accepts(mode, stack) && super.isItemValid(stack);
    }

    /** A predicate matching {@link #isItemValid} logic, for the constructor GUI's filtered slots. */
    public static java.util.function.Predicate<ItemStack> filter(Mode mode) {
        return stack -> accepts(mode, stack);
    }

    private static boolean accepts(Mode mode, ItemStack stack) {
        if (stack.isEmpty() || !EnergyItems.isEnergyItem(stack)) return false;
        return switch (mode) {
            case CHARGE -> EnergyItems.storageOf(stack).canReceive();
            case DISCHARGE -> EnergyItems.storageOf(stack).canExtract();
        };
    }
}

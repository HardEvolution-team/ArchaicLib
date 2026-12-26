/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.items.*;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/** Taking items out of any inventory. */
public final class ItemMoves {
    private ItemMoves() {}

    /** @param side of the block at {@code pos}; null if it has no inventory there or is not loaded */
    @Nullable
    public static IItemHandler at(World w, BlockPos pos, EnumFacing side) {
        TileEntity t = w.isBlockLoaded(pos) ? w.getTileEntity(pos) : null;
        return t == null || t.isInvalid() ? null : t.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, side);
    }

    /** Up to {@code most} items of one kind, from several slots, never more than one stack. {@code test} gets what a slot would give. {@code exactly}: not less than {@code most} either. */
    public static ItemStack take(IItemHandler from, Predicate<ItemStack> test, int most, boolean exactly, boolean simulate) {
        if (exactly) {
            // of each kind that is there; the first one may be too few
            for (int i = 0; i < from.getSlots(); i++) {
                ItemStack in = from.getStackInSlot(i);
                if (in.isEmpty()) continue;
                ItemStack kind = in.copy();
                int n = Math.min(most, kind.getMaxStackSize());
                Predicate<ItemStack> same = s -> ItemHandlerHelper.canItemStacksStack(s, kind) && test.test(s);
                if (take(from, same, n, true).getCount() == n) return simulate ? ItemHandlerHelper.copyStackWithSize(kind, n) : take(from, same, n, false);
            }
            return ItemStack.EMPTY;
        }
        return take(from, test, most, simulate);
    }

    public static ItemStack take(IItemHandler from, Predicate<ItemStack> test, int most, boolean simulate) {
        ItemStack out = ItemStack.EMPTY;
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack in = from.getStackInSlot(i);
            if (in.isEmpty() || !out.isEmpty() && !ItemHandlerHelper.canItemStacksStack(in, out)) continue;
            int n = Math.min(most, in.getMaxStackSize()) - out.getCount();
            if (n <= 0) break;
            ItemStack s = from.extractItem(i, n, true);
            if (s.isEmpty() || !out.isEmpty() && !ItemHandlerHelper.canItemStacksStack(s, out) || !test.test(s)) continue;
            if (!simulate) s = from.extractItem(i, s.getCount(), false);
            if (s.isEmpty()) continue;
            if (out.isEmpty()) out = s.copy(); else out.grow(s.getCount());
        }
        return out;
    }
}

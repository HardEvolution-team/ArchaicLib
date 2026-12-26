/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import com.electrifiedded.archaiclib.modern.multi.IMultiTile;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.*;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.items.*;

import javax.annotation.Nullable;
import java.util.*;

/** Which blocks are one inventory, and putting many things into one at once. */
public final class Inventories {
    private Inventories() {}

    /** the same for every block of one inventory; null without one */
    @Nullable
    public static BlockPos key(World w, BlockPos p) {
        if (!w.isBlockLoaded(p)) return null;
        TileEntity t = w.getTileEntity(p);
        if (t == null) return null;
        if (t instanceof IMultiTile) return ((IMultiTile) t).multiOrigin();
        if (t instanceof TileEntityChest) for (EnumFacing f : EnumFacing.Plane.HORIZONTAL) if (w.getBlockState(p.offset(f)).getBlock() == w.getBlockState(p).getBlock()) { BlockPos q = p.offset(f); return p.compareTo(q) < 0 ? p : q; }
        return p;
    }

    /** all or nothing; simulate first */
    public static boolean putAll(IItemHandler to, List<ItemStack> items, boolean simulate) {
        if (!simulate) { for (ItemStack s : items) ItemHandlerHelper.insertItemStacked(to, s.copy(), false); return true; }
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack s : items) left.add(s.copy());
        for (int i = 0; i < to.getSlots(); i++) {
            ItemStack in = to.getStackInSlot(i);
            int added = 0;
            for (ItemStack s : left) {
                if (s.isEmpty()) continue;
                int n = s.getCount() - to.insertItem(i, s, true).getCount();
                if (n <= 0) continue;
                if (in.isEmpty()) { in = s.copy(); n = Math.min(n, Math.min(to.getSlotLimit(i), s.getMaxStackSize())); added = n - in.getCount(); }
                else { if (!Stock.same(s, in)) continue; n = Math.min(n, Math.min(in.getMaxStackSize(), to.getSlotLimit(i)) - in.getCount() - added); if (n <= 0) continue; added += n; }
                s.shrink(n);
            }
        }
        for (ItemStack s : left) if (!s.isEmpty()) return false;
        return true;
    }
}

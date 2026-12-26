package com.electrifiedded.archaiclib.modern.recipe;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.Ingredient;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** What a recipe takes out of an inventory and tanks: planned first, done with {@link #take}. */
public final class RecipeTake {
    private final IItemHandler items;
    private final List<FluidTank> tanks;
    private final int[] fromSlot, fromTank;
    /** empty buckets and the like */
    public final List<ItemStack> containers = new ArrayList<>();

    private RecipeTake(IItemHandler i, List<FluidTank> t) {
        items = i; tanks = t;
        fromSlot = new int[i.getSlots()];
        fromTank = new int[t.size()];
    }

    /** null if something is missing */
    @Nullable
    public static RecipeTake plan(ModernRecipes.Processing r, IItemHandler items, List<FluidTank> tanks) {
        RecipeTake p = new RecipeTake(items, tanks);
        for (Ingredient i : r.inputs) if (!p.item(i)) return null;
        for (FluidStack f : r.fluids) if (!p.fluid(f)) return null;
        return p;
    }

    private boolean item(Ingredient in) {
        for (int i = 0; i < fromSlot.length; i++) {
            ItemStack s = items.getStackInSlot(i);
            if (s.getCount() <= fromSlot[i]) continue;
            ItemStack one = ItemHandlerHelper.copyStackWithSize(s, 1);
            if (!in.apply(one)) continue;
            fromSlot[i]++;
            ItemStack c = ForgeHooks.getContainerItem(one);
            if (!c.isEmpty()) containers.add(c);
            return true;
        }
        return false;
    }

    private boolean fluid(FluidStack f) {
        int need = f.amount;
        for (int i = 0; i < fromTank.length && need > 0; i++) {
            FluidStack in = tanks.get(i).getFluid();
            if (in == null || !in.isFluidEqual(f)) continue;
            int n = Math.min(need, in.amount - fromTank[i]);
            fromTank[i] += n;
            need -= n;
        }
        return need <= 0;
    }

    public void take() {
        for (int i = 0; i < fromSlot.length; i++) if (fromSlot[i] > 0) items.extractItem(i, fromSlot[i], false);
        for (int i = 0; i < fromTank.length; i++) if (fromTank[i] > 0) tanks.get(i).drainInternal(fromTank[i], true);
    }
}

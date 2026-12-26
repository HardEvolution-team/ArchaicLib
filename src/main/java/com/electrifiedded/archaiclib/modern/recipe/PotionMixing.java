/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.recipe;

import com.electrifiedded.archaiclib.modern.fluid.FluidItems;
import net.minecraft.init.Items;
import net.minecraft.item.*;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.potion.*;
import net.minecraft.util.NonNullList;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.fluids.FluidStack;

import java.util.*;

/** What a brewing stand does with three bottles, done with a bucket of the potion. */
public final class PotionMixing {
    private PotionMixing() {}

    public static List<ModernRecipes.Processing> all(String type, int heat) {
        NonNullList<ItemStack> every = NonNullList.create();
        for (Item i : Item.REGISTRY) try { i.getSubItems(CreativeTabs(), every); } catch (RuntimeException | LinkageError ignored) { }
        List<ItemStack> reagents = new ArrayList<>();
        for (ItemStack s : every) if (!s.isEmpty() && !s.hasTagCompound() && BrewingRecipeRegistry.isValidIngredient(s)) reagents.add(s);
        List<ModernRecipes.Processing> r = new ArrayList<>();
        for (Item bottle : new Item[]{Items.POTIONITEM, Items.SPLASH_POTION, Items.LINGERING_POTION}) for (PotionType p : PotionType.REGISTRY) {
            ItemStack in = PotionUtils.addPotionToItemStack(new ItemStack(bottle), p);
            FluidStack from = fluid(in);
            if (from == null) continue;
            for (ItemStack g : reagents) {
                ItemStack o = BrewingRecipeRegistry.getOutput(in.copy(), g.copy());
                FluidStack to = o.isEmpty() ? null : fluid(o);
                if (to == null || to.isFluidEqual(from)) continue;
                r.add(new ModernRecipes.Processing("potion_mixing_" + r.size(), type, Collections.singletonList(Ingredient.fromStacks(g)), Collections.emptyList(), 0, Collections.singletonList(from), Collections.singletonList(to), heat));
            }
        }
        return r;
    }
    private static net.minecraft.creativetab.CreativeTabs CreativeTabs() { return net.minecraft.creativetab.CreativeTabs.SEARCH; }
    private static FluidStack fluid(ItemStack s) {
        FluidItems.Emptied e = FluidItems.empty(s);
        if (e == null || e.fluid() == null) return null;
        FluidStack f = e.fluid().copy();
        f.amount = 1000;
        return f;
    }
}

package com.electrifiedded.archaiclib.modern.recipe;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.*;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import java.util.*;
import java.util.function.Supplier;

/**
 * Finds the recipes that may be made of what lies in an inventory without trying every recipe of the game: each one is
 * filed under the items of its rarest ingredient. Built at the first use.
 */
public final class RecipeIndex {
    private final Supplier<? extends Collection<ModernRecipes.Processing>> source;
    private Map<Item, List<ModernRecipes.Processing>> byItem;
    private final List<ModernRecipes.Processing> withoutItems = new ArrayList<>();

    public RecipeIndex(Supplier<? extends Collection<ModernRecipes.Processing>> source) { this.source = source; }

    private synchronized void build() {
        if (byItem != null) return;
        Map<Item, List<ModernRecipes.Processing>> m = new IdentityHashMap<>();
        for (ModernRecipes.Processing r : source.get()) {
            if (r.inputs.isEmpty()) { withoutItems.add(r); continue; }
            Set<Item> rarest = null;
            for (Ingredient i : r.inputs) {
                Set<Item> s = Collections.newSetFromMap(new IdentityHashMap<>());
                for (ItemStack t : i.getMatchingStacks()) s.add(t.getItem());
                if (rarest == null || s.size() < rarest.size()) rarest = s;
            }
            for (Item i : rarest) m.computeIfAbsent(i, k -> new ArrayList<>()).add(r);
        }
        byItem = m;
    }

    /** recipes worth a closer look, each once */
    public Collection<ModernRecipes.Processing> candidates(IItemHandler inv) {
        build();
        Set<ModernRecipes.Processing> out = new LinkedHashSet<>(withoutItems);
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty()) out.addAll(byItem.getOrDefault(s.getItem(), Collections.emptyList()));
        }
        return out;
    }

    // ---- crafting table recipes for machines ----

    /** the plain kinds only: other recipe classes may look at more than their ingredients */
    private static boolean plain(IRecipe r, boolean shapeless) {
        Class<?> c = r.getClass();
        if (r.isDynamic() || r.getRegistryName() == null || r.getRecipeOutput().isEmpty() || r.getRegistryName().getPath().endsWith("_manual_only")) return false;
        return c == ShapelessRecipes.class || c == ShapelessOreRecipe.class || !shapeless && (c == ShapedRecipes.class || c == ShapedOreRecipe.class);
    }

    private static List<Ingredient> filled(IRecipe r) {
        List<Ingredient> l = new ArrayList<>();
        for (Ingredient i : r.getIngredients()) if (i != Ingredient.EMPTY) l.add(i);
        return l;
    }

    private static ModernRecipes.Processing of(IRecipe r, String type, List<Ingredient> in) {
        return new ModernRecipes.Processing(r.getRegistryName().toString(), type, in, Collections.singletonList(new ModernRecipes.Output(r.getRecipeOutput().copy(), 1)), 0);
    }

    /** four or nine of the same */
    public static boolean compresses(IRecipe r) { return plain(r, false) && same(filled(r)); }

    private static boolean same(List<Ingredient> l) {
        if (l.size() != 4 && l.size() != 9) return false;
        ItemStack[] first = l.get(0).getMatchingStacks();
        if (first.length == 0) return false;
        for (Ingredient i : l) {
            if (i == l.get(0)) continue;
            if (i.getMatchingStacks().length != first.length) return false;
            for (ItemStack s : first) if (!i.apply(s)) return false;
        }
        return true;
    }

    /** shapeless recipes of at least two ingredients that do not {@link #compresses} */
    public static List<ModernRecipes.Processing> shapeless(String type) {
        List<ModernRecipes.Processing> out = new ArrayList<>();
        for (IRecipe r : CraftingManager.REGISTRY) {
            if (!plain(r, true)) continue;
            List<Ingredient> in = filled(r);
            if (in.size() > 1 && !same(in)) out.add(of(r, type, in));
        }
        return out;
    }

    public static List<ModernRecipes.Processing> compressing(String type) {
        List<ModernRecipes.Processing> out = new ArrayList<>();
        for (IRecipe r : CraftingManager.REGISTRY) if (compresses(r)) out.add(of(r, type, filled(r)));
        return out;
    }
}

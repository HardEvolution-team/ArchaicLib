package com.electrifiedded.archaiclib.haev.example.machine;

import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A named registry of {@link MultiblockRecipe}s, keyed by a unique string {@link #getId() id}
 * (e.g. {@code "test_assembler"}). Every map registers itself into the static {@link #REGISTRY}
 * on construction; that global map is how the JEI integration auto-discovers a recipe page per
 * machine type without any per-machine wiring.
 */
public class MultiblockRecipeMap {

    /** Global registry of every recipe map, in insertion order. Iterated by the JEI plugin. */
    public static final Map<String, MultiblockRecipeMap> REGISTRY = new LinkedHashMap<>();

    private final String id;
    private final List<MultiblockRecipe> recipes = new ArrayList<>();

    public MultiblockRecipeMap(String id) {
        this.id = id;
        REGISTRY.put(id, this); // replaces any prior map with the same id (idempotent re-init)
    }

    public String getId() { return id; }

    /** Add a recipe and return {@code this} for fluent chaining. */
    public MultiblockRecipeMap add(MultiblockRecipe recipe) {
        if (recipe != null) recipes.add(recipe);
        return this;
    }

    public List<MultiblockRecipe> getRecipes() {
        return Collections.unmodifiableList(recipes);
    }

    /** First recipe whose inputs are satisfied by the given handlers, or null. */
    @Nullable
    public MultiblockRecipe findRecipe(@Nullable IItemHandler items, @Nullable IFluidHandler fluids) {
        for (MultiblockRecipe r : recipes) {
            if (r.matches(items, fluids)) return r;
        }
        return null;
    }

    /** Index of {@code recipe} in this map, or -1. Used for compact NBT persistence. */
    public int indexOf(MultiblockRecipe recipe) {
        return recipes.indexOf(recipe);
    }

    @Nullable
    public MultiblockRecipe getByIndex(int index) {
        return (index >= 0 && index < recipes.size()) ? recipes.get(index) : null;
    }
}

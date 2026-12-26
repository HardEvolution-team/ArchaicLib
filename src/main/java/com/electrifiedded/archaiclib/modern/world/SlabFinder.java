/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.BlockSlab;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.*;
import net.minecraft.item.crafting.*;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.*;

/** The slab that is made of three of a block. */
public final class SlabFinder {
    private SlabFinder() {}
    private static final Map<String, Optional<IBlockState>> KNOWN = new HashMap<>();

    @Nullable
    public static IBlockState of(ItemStack s) { return s.isEmpty() ? null : KNOWN.computeIfAbsent(s.getItem().getRegistryName() + "@" + s.getMetadata(), k -> Optional.ofNullable(find(s))).orElse(null); }
    @SuppressWarnings("deprecation")
    @Nullable
    private static IBlockState find(ItemStack s) {
        for (IRecipe r : ForgeRegistries.RECIPES) {
            ItemStack o = r.getRecipeOutput();
            if (!(o.getItem() instanceof ItemBlock) || !(((ItemBlock) o.getItem()).getBlock() instanceof BlockSlab) || r.getIngredients().size() != 3) continue;
            boolean fits = true;
            for (Ingredient i : r.getIngredients()) fits &= i.apply(s);
            if (fits) return ((ItemBlock) o.getItem()).getBlock().getStateFromMeta(o.getItem().getMetadata(o.getMetadata())).withProperty(BlockSlab.HALF, BlockSlab.EnumBlockHalf.BOTTOM);
        }
        return null;
    }
}

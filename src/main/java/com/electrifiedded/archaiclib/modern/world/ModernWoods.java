package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.item.*;
import net.minecraft.item.crafting.*;
import net.minecraftforge.oredict.OreDictionary;

import javax.annotation.Nullable;
import java.util.*;

/** Planks and the log they are made of, for vanilla and modded wood. */
public final class ModernWoods {
    private ModernWoods() {}
    private static final Map<IBlockState, IBlockState> LOGS = new HashMap<>();

    /** null = no planks */
    @Nullable
    @SuppressWarnings("deprecation")
    public static IBlockState planks(ItemStack st) {
        if (st.isEmpty() || !(st.getItem() instanceof ItemBlock)) return null;
        for (int id : OreDictionary.getOreIDs(st)) if (OreDictionary.getOreName(id).equals("plankWood")) return ((ItemBlock) st.getItem()).getBlock().getStateFromMeta(st.getItem().getMetadata(st.getMetadata()));
        return null;
    }

    /** oak if nothing is known */
    public static synchronized IBlockState logOf(IBlockState planks) { return LOGS.computeIfAbsent(planks, ModernWoods::find); }

    @SuppressWarnings("deprecation")
    private static IBlockState find(IBlockState p) {
        if (p.getBlock() == Blocks.PLANKS) {
            BlockPlanks.EnumType t = p.getValue(BlockPlanks.VARIANT);
            return t.getMetadata() < 4 ? Blocks.LOG.getDefaultState().withProperty(BlockOldLog.VARIANT, t) : Blocks.LOG2.getDefaultState().withProperty(BlockNewLog.VARIANT, t);
        }
        int meta = p.getBlock().getMetaFromState(p);
        // the recipe log -> planks
        for (IRecipe r : CraftingManager.REGISTRY) {
            ItemStack out = r.getRecipeOutput();
            if (Block.getBlockFromItem(out.getItem()) != p.getBlock() || out.getMetadata() != meta || r.getIngredients().size() != 1) continue;
            for (ItemStack in : r.getIngredients().get(0).getMatchingStacks())
                if (in.getItem() instanceof ItemBlock) {
                    int m = in.getMetadata() == OreDictionary.WILDCARD_VALUE ? 0 : in.getMetadata();
                    return ((ItemBlock) in.getItem()).getBlock().getStateFromMeta(m);
                }
        }
        return Blocks.LOG.getDefaultState();
    }
}

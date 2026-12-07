package com.electrifiedded.archaiclib.legacy.item;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * 1.7.10 MCP field names of {@code net.minecraft.init.Blocks} / {@code Items} (as they appear in decompiled 1.7 source,
 * e.g. {@code Items.potionitem}, {@code Blocks.lit_furnace}) -> 1.12 objects. In 1.7 the MCP field name is the registry
 * name nearly everywhere; the few renamed entries are mapped here. Blocks without an item form resolve to
 * {@link Items#AIR} via {@link #blockItem}, so {@code new ItemStack(...)} gives an empty stack, as 1.7 gave a null item.
 */
public final class LegacyItems17 {
    private static final Map<String, String> ITEM_RENAMES = new HashMap<>();
    private static final Map<String, String> BLOCK_RENAMES = new HashMap<>();

    static {
        ITEM_RENAMES.put("potionitem", "potion");
    }

    private LegacyItems17() {}

    /** 1.7 {@code Items.<name>}; unknown -> {@link Items#AIR}. Accepts "minecraft:x" and modded "mod:x" too. */
    public static Item item(String name) {
        String n = ITEM_RENAMES.getOrDefault(name, name);
        Item i = ForgeRegistries.ITEMS.getValue(loc(n));
        return i == null ? Items.AIR : i;
    }

    /** 1.7 {@code Blocks.<name>}; unknown -> {@link Blocks#AIR}. */
    public static Block block(String name) {
        String n = BLOCK_RENAMES.getOrDefault(name, name);
        Block b = ForgeRegistries.BLOCKS.getValue(loc(n));
        return b == null ? Blocks.AIR : b;
    }

    /** The item form of 1.7 {@code Blocks.<name>} ({@code Item.getItemFromBlock}); none -> {@link Items#AIR}. */
    public static Item blockItem(String name) {
        return Item.getItemFromBlock(block(name));
    }

    /** {@code new ItemStack(Items.<name>, 1, meta)}, falling back to the block item. Empty if neither exists. */
    public static ItemStack stack(String name, int meta) {
        Item i = item(name);
        if (i == Items.AIR) i = blockItem(name);
        return i == Items.AIR ? ItemStack.EMPTY : new ItemStack(i, 1, meta);
    }

    private static ResourceLocation loc(String n) {
        return new ResourceLocation(n.indexOf(':') < 0 ? "minecraft:" + n : n);
    }
}

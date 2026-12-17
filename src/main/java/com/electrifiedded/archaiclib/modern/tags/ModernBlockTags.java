package com.electrifiedded.archaiclib.modern.tags;

import net.minecraft.block.*;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 1.13+ block tags ("minecraft:doors", "forge:glass", "c:glass_panes"...) as 1.12 predicates.
 * Namespace minecraft/forge/c is ignored for built-ins; mods register their own (e.g. "man:container").
 */
public final class ModernBlockTags {
    private static final Map<String, Predicate<IBlockState>> TAGS = new ConcurrentHashMap<>();

    private ModernBlockTags() {}

    static {
        put("doors", s -> s.getBlock() instanceof BlockDoor);
        put("wooden_doors", s -> s.getBlock() instanceof BlockDoor && s.getMaterial() == Material.WOOD);
        put("trapdoors", s -> s.getBlock() instanceof BlockTrapDoor);
        put("fences", s -> s.getBlock() instanceof BlockFence);
        put("wooden_fences", s -> s.getBlock() instanceof BlockFence && s.getMaterial() == Material.WOOD);
        put("fence_gates", s -> s.getBlock() instanceof BlockFenceGate);
        put("walls", s -> s.getBlock() instanceof BlockWall);
        put("glass", s -> s.getMaterial() == Material.GLASS && !(s.getBlock() instanceof BlockPane) && s.isFullCube());
        put("glass_panes", s -> s.getBlock() instanceof BlockPane && s.getMaterial() == Material.GLASS);
        put("impermeable", s -> s.getMaterial() == Material.GLASS && s.isFullCube());
        put("leaves", s -> s.getBlock() instanceof BlockLeaves);
        put("logs", s -> s.getBlock() instanceof BlockLog);
        put("planks", s -> s.getBlock() == Blocks.PLANKS);
        put("wool", s -> s.getBlock() == Blocks.WOOL);
        put("beds", s -> s.getBlock() instanceof BlockBed);
        put("stairs", s -> s.getBlock() instanceof BlockStairs);
        put("slabs", s -> s.getBlock() instanceof BlockSlab);
        put("buttons", s -> s.getBlock() instanceof BlockButton);
        put("pressure_plates", s -> s.getBlock() instanceof BlockBasePressurePlate);
        put("rails", s -> s.getBlock() instanceof BlockRailBase);
        put("flowers", s -> s.getBlock() instanceof BlockFlower);
        put("small_flowers", s -> s.getBlock() instanceof BlockFlower);
        put("saplings", s -> s.getBlock() instanceof BlockSapling);
        put("sand", s -> s.getBlock() instanceof BlockSand);
        put("ice", s -> s.getMaterial() == Material.ICE || s.getMaterial() == Material.PACKED_ICE);
        put("snow", s -> s.getMaterial() == Material.SNOW || s.getMaterial() == Material.CRAFTED_SNOW);
        put("dirt", s -> s.getBlock() == Blocks.DIRT || s.getBlock() == Blocks.GRASS || s.getBlock() == Blocks.MYCELIUM);
        put("stone", s -> s.getBlock() == Blocks.STONE);
        put("cobblestone", s -> s.getBlock() == Blocks.COBBLESTONE || s.getBlock() == Blocks.MOSSY_COBBLESTONE);
        put("chests", s -> s.getBlock() instanceof BlockChest);
        put("torches", s -> s.getBlock() instanceof BlockTorch);
        put("crops", s -> s.getBlock() instanceof BlockCrops);
        put("signs", s -> s.getBlock() instanceof BlockSign);
        put("carpets", s -> s.getBlock() instanceof BlockCarpet);
        put("climbable", s -> s.getBlock() instanceof BlockLadder || s.getBlock() instanceof BlockVine);
        put("ores", s -> s.getBlock() instanceof BlockOre || s.getBlock() instanceof BlockRedstoneOre);
    }

    private static void put(String n, Predicate<IBlockState> p) { TAGS.put(n, p); }

    /** register a tag; "ns:path" keeps its namespace, built-ins are found by path for minecraft/forge/c */
    public static void register(String tag, Predicate<IBlockState> p) { TAGS.put(tag.toLowerCase(Locale.ROOT), p); }

    public static boolean is(IBlockState state, String tag) {
        if (state == null) return false;
        String t = tag.toLowerCase(Locale.ROOT);
        Predicate<IBlockState> p = TAGS.get(t);
        if (p == null) {
            int c = t.indexOf(':');
            String ns = c < 0 ? "minecraft" : t.substring(0, c);
            if (ns.equals("minecraft") || ns.equals("forge") || ns.equals("c")) p = TAGS.get(t.substring(c + 1));
        }
        return p != null && p.test(state);
    }
}

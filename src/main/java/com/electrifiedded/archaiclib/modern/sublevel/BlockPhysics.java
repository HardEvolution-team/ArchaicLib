package com.electrifiedded.archaiclib.modern.sublevel;

import net.minecraft.block.Block;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Mass, friction and restitution of blocks. A block that no rule names weighs 1, has friction 1 and does not bounce.
 * Mods add rules with {@link #mass}, {@link #friction} and {@link #restitution}; a later rule wins.
 */
public final class BlockPhysics {
    private BlockPhysics() {}

    private static final class Rule {
        final Predicate<IBlockState> when;
        final double value;
        Rule(Predicate<IBlockState> when, double value) { this.when = when; this.value = value; }
    }

    private static final List<Rule> MASS = new ArrayList<>(), FRICTION = new ArrayList<>(), RESTITUTION = new ArrayList<>();
    private static final Map<IBlockState, double[]> CACHE = new IdentityHashMap<>();
    private static boolean defaults;

    public static synchronized void mass(Predicate<IBlockState> when, double kilograms) { MASS.add(new Rule(when, kilograms)); CACHE.clear(); }
    public static synchronized void friction(Predicate<IBlockState> when, double factor) { FRICTION.add(new Rule(when, factor)); CACHE.clear(); }
    public static synchronized void restitution(Predicate<IBlockState> when, double value) { RESTITUTION.add(new Rule(when, value)); CACHE.clear(); }

    /** mass, friction, restitution */
    static synchronized double[] of(IBlockState state) {
        if (!defaults) defaults();
        double[] known = CACHE.get(state);
        if (known == null) CACHE.put(state, known = new double[]{pick(MASS, state, 1), pick(FRICTION, state, 1), pick(RESTITUTION, state, 0)});
        return known;
    }

    private static double pick(List<Rule> rules, IBlockState state, double otherwise) {
        for (int i = rules.size() - 1; i >= 0; i--) if (rules.get(i).when.test(state)) return rules.get(i).value;
        return otherwise;
    }

    private static boolean ore(IBlockState s, Predicate<String> name) {
        ItemStack stack = new ItemStack(s.getBlock(), 1, s.getBlock().damageDropped(s));
        if (stack.isEmpty()) return false;
        for (int id : OreDictionary.getOreIDs(stack)) if (name.test(OreDictionary.getOreName(id))) return true;
        return false;
    }

    private static boolean named(IBlockState s, String... endings) {
        String path = String.valueOf(s.getBlock().getRegistryName());
        for (String e : endings) if (path.endsWith(e)) return true;
        return false;
    }

    private static double slab(IBlockState s) { return s.getBlock() instanceof BlockSlab && ((BlockSlab) s.getBlock()).isDouble() ? 2 : 1; }

    /** The rules go in front of those that mods added before the first block was asked for. */
    private static void defaults() {
        defaults = true;
        List<Rule> added = new ArrayList<>(MASS), friction = new ArrayList<>(FRICTION), bounce = new ArrayList<>(RESTITUTION);
        MASS.clear();
        FRICTION.clear();
        RESTITUTION.clear();
        Predicate<IBlockState> wooden = s -> s.getMaterial() == net.minecraft.block.material.Material.WOOD;
        Predicate<IBlockState> slabOrStairs = s -> s.getBlock() instanceof BlockSlab || s.getBlock() instanceof net.minecraft.block.BlockStairs;
        // light: wood, slabs, stairs, chests
        twice(wooden.or(slabOrStairs).or(s -> s.getBlock() == Blocks.CHEST), .5);
        // stone slabs are of normal weight
        twice(s -> s.getBlock() instanceof BlockSlab && s.getMaterial() == net.minecraft.block.material.Material.ROCK, 1);
        // heavy: stones, cobblestones, obsidian
        twice(s -> s.getBlock() == Blocks.STONE || s.getBlock() == Blocks.OBSIDIAN || ore(s, n -> n.startsWith("stone") || n.equals("cobblestone")), 2);
        // super heavy: blocks of metals and gems, anvils
        twice(s -> s.getBlock() == Blocks.ANVIL || s.isFullCube() && ore(s, n -> n.startsWith("block") && !n.startsWith("blockGlass")), 4);
        // super light: what is thin, hollow or soft
        Predicate<IBlockState> thin = s -> {
            Block b = s.getBlock();
            return b instanceof net.minecraft.block.BlockFence || b instanceof net.minecraft.block.BlockFenceGate || b instanceof net.minecraft.block.BlockTrapDoor
                    || b instanceof net.minecraft.block.BlockDoor || b instanceof net.minecraft.block.BlockCarpet || b instanceof net.minecraft.block.BlockLeaves
                    || b instanceof net.minecraft.block.BlockSapling || b instanceof net.minecraft.block.BlockPane || b instanceof net.minecraft.block.BlockLadder
                    || b == Blocks.WOOL || b == Blocks.SNOW_LAYER || b == Blocks.WATERLILY || b == Blocks.END_ROD || b == Blocks.FLOWER_POT
                    || b == Blocks.COCOA || named(s, "_chain", "lantern");
        };
        twice(thin.or(wooden.and(slabOrStairs)), .25);
        FRICTION.add(new Rule(s -> s.getBlock() == Blocks.ICE || s.getBlock() == Blocks.PACKED_ICE || s.getBlock() == Blocks.FROSTED_ICE, 0));
        FRICTION.add(new Rule(s -> s.getBlock() == Blocks.SOUL_SAND || s.getBlock() == Blocks.CACTUS, 1.65));
        RESTITUTION.add(new Rule(s -> s.getBlock() == Blocks.SLIME_BLOCK, .5));
        MASS.addAll(added);
        FRICTION.addAll(friction);
        RESTITUTION.addAll(bounce);
    }

    /** a double slab weighs as two */
    private static void twice(Predicate<IBlockState> when, double mass) {
        MASS.add(new Rule(when, mass));
        MASS.add(new Rule(when.and(s -> slab(s) == 2), mass * 2));
    }
}

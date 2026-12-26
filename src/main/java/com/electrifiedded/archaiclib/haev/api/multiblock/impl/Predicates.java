package com.electrifiedded.archaiclib.haev.api.multiblock.impl;

import com.electrifiedded.archaiclib.haev.api.multiblock.BlockWorldState;
import com.electrifiedded.archaiclib.haev.api.multiblock.IPredicate;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.block.material.Material;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.oredict.OreDictionary;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Factory of immutable {@link IPredicate}s — the predicate registry (requirement §1.2, §4).
 * Every returned predicate is stateless after construction and safe to evaluate from many
 * threads without locking.
 *
 * <ul>
 *   <li>{@link #block} / {@link #state} / {@link #stateIgnoring} — exact block / full state /
 *       state ignoring chosen properties (e.g. facing)</li>
 *   <li>{@link #ore} — OreDictionary / Forge-tag match</li>
 *   <li>{@link #capability} — "any block exposing capability X"</li>
 *   <li>{@link #any} / {@link #air} — wildcards</li>
 *   <li>{@link #or} / {@link #count} — combinators and min/max-count wrapping</li>
 * </ul>
 */
public final class Predicates {

    private Predicates() {}

    /** Any state of {@code block}. */
    public static IPredicate block(Block block) {
        return new IPredicate() {
            @Override public boolean test(BlockWorldState s) { return s.getBlock() == block; }
            @Override public String describe() { return "block=" + regName(block); }
            @Override public Block previewBlock() { return block; }
        };
    }

    /**
     * {@code block} whose property named {@code propName} equals {@code valueName} (e.g. an avaritia
     * {@code block_resource} with {@code type=neutronium} vs {@code type=infinity}). Exposes the exact
     * matching state for previews / wand building. If the block or property is missing, degrades to
     * {@link #block} (any state) so a missing dependency never hard-fails.
     */
    public static IPredicate blockVariant(Block block, String propName, String valueName) {
        if (block == null) {
            return named("missing-block", s -> false);
        }
        IProperty<?> prop = null;
        for (IProperty<?> p : block.getDefaultState().getPropertyKeys()) {
            if (p.getName().equals(propName)) { prop = p; break; }
        }
        if (prop == null) return block(block); // property not present — match any state
        final IProperty<?> fprop = prop;
        IBlockState target = null;
        for (IBlockState st : block.getBlockState().getValidStates()) {
            if (valueMatches(st, fprop, valueName)) { target = st; break; }
        }
        final IBlockState ftarget = target != null ? target : block.getDefaultState();
        return new IPredicate() {
            @Override public boolean test(BlockWorldState s) {
                return s.getBlock() == block && valueMatches(s.getBlockState(), fprop, valueName);
            }
            @Override public String describe() { return "block=" + regName(block) + "[" + propName + "=" + valueName + "]"; }
            @Override public Block previewBlock() { return block; }
            @Override public IBlockState previewState() { return ftarget; }
        };
    }

    /** True if {@code state}'s value for {@code prop} has the name {@code valueName}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean valueMatches(IBlockState state, IProperty<?> prop, String valueName) {
        if (!state.getPropertyKeys().contains(prop)) return false;
        Comparable<?> val = state.getValue(prop);
        return ((IProperty) prop).getName((Comparable) val).equals(valueName);
    }

    /** Exactly this blockstate (all properties significant). */
    public static IPredicate state(IBlockState target) {
        return named("state=" + target, s -> s.getBlockState() == target);
    }

    /** This block, matching all properties except the {@code ignored} ones. */
    public static IPredicate stateIgnoring(IBlockState target, IProperty<?>... ignored) {
        Set<IProperty<?>> skip = new HashSet<>(Arrays.asList(ignored));
        Block block = target.getBlock();
        return named("state~=" + regName(block), s -> {
            if (s.getBlock() != block) return false;
            IBlockState cur = s.getBlockState();
            for (Map.Entry<IProperty<?>, Comparable<?>> e : target.getProperties().entrySet()) {
                IProperty<?> prop = e.getKey();
                if (skip.contains(prop)) continue;
                if (!cur.getProperties().containsKey(prop)) return false;
                if (!cur.getValue(prop).equals(e.getValue())) return false;
            }
            return true;
        });
    }

    /** Any block registered under the OreDictionary name {@code oreName} (Forge tags too). */
    public static IPredicate ore(String oreName) {
        int id = OreDictionary.getOreID(oreName); // stable id, registers name if new
        return new IPredicate() {
            @Override public boolean test(BlockWorldState s) { return s.hasOre(id); }
            @Override public int[] probedOres() { return new int[]{id}; }
            @Override public String describe() { return "ore=" + oreName; }
        };
    }

    /** Any block whose tile-entity exposes {@code cap} (e.g. energy/fluid/item storage). */
    public static IPredicate capability(Capability<?> cap) {
        Set<Capability<?>> caps = java.util.Collections.singleton(cap);
        return new IPredicate() {
            @Override public boolean test(BlockWorldState s) { return s.hasCapability(cap); }
            @Override public Set<Capability<?>> probedCapabilities() { return caps; }
            @Override public String describe() { return "capability"; }
        };
    }

    /** Wildcard: any block (including air). */
    public static IPredicate any() {
        return named("any", s -> true);
    }

    /** Wildcard: strictly air. */
    public static IPredicate air() {
        return named("air", s -> s.getBlockState().getMaterial() == Material.AIR);
    }

    /** OR of several predicates (a symbol matching any of them). */
    public static IPredicate or(IPredicate... options) {
        Set<Capability<?>> caps = new HashSet<>();
        java.util.List<Integer> ores = new java.util.ArrayList<>();
        for (IPredicate p : options) {
            caps.addAll(p.probedCapabilities());
            for (int o : p.probedOres()) ores.add(o);
        }
        int[] oreArr = ores.stream().mapToInt(Integer::intValue).toArray();
        return new IPredicate() {
            @Override public boolean test(BlockWorldState s) {
                for (IPredicate p : options) if (p.test(s)) return true;
                return false;
            }
            @Override public Set<Capability<?>> probedCapabilities() { return caps; }
            @Override public int[] probedOres() { return oreArr; }
            @Override public String describe() {
                StringBuilder sb = new StringBuilder("or(");
                for (int i = 0; i < options.length; i++) {
                    if (i > 0) sb.append('|');
                    sb.append(options[i].describe());
                }
                return sb.append(')').toString();
            }
        };
    }

    /**
     * Wrap {@code base} with a whole-structure min/max match count (analogous to GTCEu
     * ability minCount/maxCount). Use {@link Integer#MAX_VALUE} for "unbounded".
     */
    public static IPredicate count(IPredicate base, int min, int max) {
        return new IPredicate() {
            @Override public boolean test(BlockWorldState s) { return base.test(s); }
            @Override public int minCount() { return min; }
            @Override public int maxCount() { return max; }
            @Override public Set<Capability<?>> probedCapabilities() { return base.probedCapabilities(); }
            @Override public int[] probedOres() { return base.probedOres(); }
            @Override public String describe() { return base.describe() + "{" + min + ".." + max + "}"; }
        };
    }

    // --- helpers ---

    private static IPredicate named(String desc, TestFn fn) {
        return new IPredicate() {
            @Override public boolean test(BlockWorldState s) { return fn.test(s); }
            @Override public String describe() { return desc; }
        };
    }

    private static String regName(Block block) {
        return block.getRegistryName() == null ? block.toString() : block.getRegistryName().toString();
    }

    @FunctionalInterface
    private interface TestFn {
        boolean test(BlockWorldState s);
    }
}

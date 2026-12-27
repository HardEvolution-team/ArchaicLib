package com.electrifiedded.archaiclib.crafting;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.oredict.OreDictionary;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Prices of all items derived from the prices of raw materials through crafting and smelting recipes
 * (an item costs as much as its cheapest recipe). Made for big packs: instead of walking the recipe tree of
 * every item, which grows exponentially with ore dictionary options, all prices are lowered together in rounds
 * until nothing changes, so the work is linear in the number of recipes.
 *
 * <p>Use on the server thread: call {@link #step} once per tick with a time budget until it returns true, then
 * ask {@link #price}. The recipe graph is compiled once per game and shared; recipes have to be final by then.
 */
public final class RecipePrices {

    /** Highest price; a stack of 64 still fits an int. */
    public static final int MAX_PRICE = 10_000_000;
    private static final int UNKNOWN = Integer.MAX_VALUE;
    private static final int MAX_ROUNDS = 64;

    private static Graph shared;

    private final Map<String, Integer> fixed;
    private final Map<Item, Integer> defaults;
    private Graph graph;
    private int[] prices;
    private BitSet pinned;
    private int round;
    private boolean done;

    /**
     * @param fixed    prices of raw materials by {@link #key}; recipes never change them
     * @param defaults prices of items (any metadata) that recipes may only make cheaper
     */
    public RecipePrices(Map<String, Integer> fixed, Map<Item, Integer> defaults) {
        this.fixed = fixed;
        this.defaults = defaults;
    }

    /** {@code mod:item@meta}, metadata 0 for items without subtypes. */
    public static String key(ItemStack s) {
        return key(s.getItem(), s.getHasSubtypes() ? s.getMetadata() : 0);
    }

    private static String key(Item item, int meta) {
        ResourceLocation id = item.getRegistryName();
        return (id == null ? "?" : id.toString()) + "@" + meta;
    }

    public boolean isDone() {
        return done;
    }

    /** Works for about {@code nanos} nanoseconds. True when all prices are known. */
    public boolean step(long nanos) {
        if (done) return true;
        long end = System.nanoTime() + nanos;
        if (graph == null) {
            if (shared == null) shared = new Graph();
            if (!shared.compile(end)) return false;
            graph = shared;
            start();
        }
        while (System.nanoTime() < end) {
            if (!graph.relax(prices, pinned) || ++round >= MAX_ROUNDS) {
                done = true;
                return true;
            }
        }
        return false;
    }

    private void start() {
        int n = graph.items.size();
        prices = new int[n];
        pinned = new BitSet(n);
        for (int i = 0; i < n; i++) {
            Integer p = fixed.get(graph.keys.get(i));
            if (p != null) pinned.set(i);
            else p = defaults.get(graph.items.get(i));
            prices[i] = p == null || p <= 0 ? UNKNOWN : p;
        }
    }

    /** Price of one item, -1 if it is not known (or not calculated yet). */
    public int price(ItemStack stack) {
        if (!done || stack.isEmpty()) return -1;
        int node = graph.find(stack.getItem(), Graph.meta(stack));
        if (node >= 0) return prices[node] == UNKNOWN ? -1 : prices[node];
        Integer p = fixed.get(key(stack));
        if (p == null) p = defaults.get(stack.getItem());
        return p == null || p <= 0 ? -1 : p;
    }

    /** Items are nodes; a group is a set of interchangeable items; a recipe takes the cheapest of each group. */
    private static final class Graph {

        final List<Item> items = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        private final Map<Item, Int2IntOpenHashMap> nodes = new IdentityHashMap<>();

        private final Object2IntOpenHashMap<IntArrayList> groupIds = new Object2IntOpenHashMap<>();
        private final List<int[]> groups = new ArrayList<>();
        private final List<Rule> rules = new ArrayList<>();
        /** nodes that have a recipe giving the plain item, without NBT */
        private final BitSet plain = new BitSet();

        private List<IRecipe> crafting;
        private List<Map.Entry<ItemStack, ItemStack>> smelting;
        private int next;
        private boolean ready;
        private int[] cheapest;

        private static final class Rule {
            final int out, count, extra;
            final int[] in;
            final boolean tagged;

            Rule(int out, int count, int extra, int[] in, boolean tagged) {
                this.out = out;
                this.count = count;
                this.extra = extra;
                this.in = in;
                this.tagged = tagged;
            }
        }

        Graph() {
            groupIds.defaultReturnValue(-1);
        }

        static int meta(ItemStack s) {
            int m = s.getHasSubtypes() ? s.getMetadata() : 0;
            return m == OreDictionary.WILDCARD_VALUE ? 0 : m;
        }

        int find(Item item, int meta) {
            Int2IntOpenHashMap m = nodes.get(item);
            return m == null ? -1 : m.get(meta);
        }

        private int node(ItemStack s) {
            Item item = s.getItem();
            int meta = meta(s);
            Int2IntOpenHashMap m = nodes.get(item);
            if (m == null) {
                m = new Int2IntOpenHashMap(4);
                m.defaultReturnValue(-1);
                nodes.put(item, m);
            }
            int n = m.get(meta);
            if (n < 0) {
                n = items.size();
                m.put(meta, n);
                items.add(item);
                keys.add(key(item, meta));
            }
            return n;
        }

        private int group(IntArrayList options) {
            int g = groupIds.getInt(options);
            if (g < 0) {
                g = groups.size();
                groupIds.put(options, g);
                groups.add(options.toIntArray());
            }
            return g;
        }

        boolean compile(long end) {
            if (ready) return true;
            if (crafting == null) {
                crafting = new ArrayList<>(ForgeRegistries.RECIPES.getValuesCollection());
                smelting = new ArrayList<>(FurnaceRecipes.instance().getSmeltingList().entrySet());
            }
            int total = crafting.size() + smelting.size();
            while (next < total) {
                int i = next++;
                try {
                    if (i < crafting.size()) addCrafting(crafting.get(i));
                    else addSmelting(smelting.get(i - crafting.size()));
                } catch (RuntimeException ignored) {
                    // a broken recipe of some mod only loses its own price
                }
                if (System.nanoTime() >= end) return false;
            }
            // NBT variants (charged, enchanted) must not set the price of the plain item
            rules.removeIf(r -> r.tagged && plain.get(r.out));
            cheapest = new int[groups.size()];
            groupIds.clear();
            crafting = null;
            smelting = null;
            ready = true;
            return true;
        }

        private void addCrafting(IRecipe r) {
            ItemStack out = r.getRecipeOutput();
            if (out.isEmpty() || r.isDynamic()) return;
            IntArrayList in = new IntArrayList();
            for (Ingredient ing : r.getIngredients()) {
                if (ing == Ingredient.EMPTY) continue;
                IntOpenHashSet options = new IntOpenHashSet();
                for (ItemStack s : ing.getMatchingStacks()) if (!s.isEmpty()) options.add(node(s));
                if (options.isEmpty()) return; // nothing fits this slot: cannot be crafted
                int[] sorted = options.toIntArray();
                Arrays.sort(sorted);
                in.add(group(new IntArrayList(sorted)));
            }
            if (!in.isEmpty()) add(out, 0, out.getCount(), in.toIntArray());
        }

        private void addSmelting(Map.Entry<ItemStack, ItemStack> e) {
            ItemStack in = e.getKey(), out = e.getValue();
            if (in.isEmpty() || out.isEmpty()) return;
            add(out, 1, 1, new int[]{group(new IntArrayList(new int[]{node(in)}))});
        }

        private void add(ItemStack out, int extra, int count, int[] in) {
            int n = node(out);
            boolean tagged = out.getTagCompound() != null && !out.getTagCompound().isEmpty();
            if (!tagged) plain.set(n);
            rules.add(new Rule(n, Math.max(1, count), extra, in, tagged));
        }

        /** One round over all recipes. False when no price has changed. */
        boolean relax(int[] prices, BitSet pinned) {
            for (int g = 0; g < cheapest.length; g++) {
                int best = UNKNOWN;
                for (int n : groups.get(g)) best = Math.min(best, prices[n]);
                cheapest[g] = best;
            }
            boolean changed = false;
            for (Rule r : rules) {
                if (pinned.get(r.out)) continue;
                long sum = 0;
                for (int g : r.in) {
                    if (cheapest[g] == UNKNOWN) { sum = -1; break; }
                    sum += cheapest[g];
                }
                if (sum < 0) continue;
                int p = (int) Math.max(1, Math.min(MAX_PRICE, sum / r.count + r.extra));
                if (p < prices[r.out]) {
                    prices[r.out] = p;
                    changed = true;
                }
            }
            return changed;
        }
    }
}

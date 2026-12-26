package com.electrifiedded.archaiclib.modern.recipe;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.nbt.NBTTagCompound;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * A recipe of several machine steps, gone through a number of times. Between the steps the item is an
 * {@link AssemblyItem} that knows how far it has come. The machines see each step as an ordinary recipe, see
 * {@link ModernRecipes#steps}.
 */
public final class Assembly {
    private static final String TAG = "SequencedAssembly";
    public final String id;
    public final Ingredient input;
    public final ItemStack between;
    public final int loops;
    public final List<Step> steps = new ArrayList<>();
    /** the chance of each is a weight; the first one is what the recipe is for */
    public final List<ModernRecipes.Output> results;

    Assembly(String id, Ingredient input, ItemStack between, int loops, List<ModernRecipes.Output> results) {
        this.id = id; this.input = input; this.between = between; this.loops = loops; this.results = results;
    }

    /** One step as a recipe of its machine. */
    public static final class Step extends ModernRecipes.Processing {
        public final Assembly of;
        public final int index;
        Step(Assembly of, int index, ModernRecipes.Processing p) {
            super(of.id + "/" + index, p.type, p.inputs, Collections.singletonList(new ModernRecipes.Output(of.between, 1)), p.time, p.fluids, Collections.emptyList(), p.heat);
            this.of = of;
            this.index = index;
        }
        @Override public boolean takes(ItemStack s) { int n = of.done(s); return n >= 0 && n % of.steps.size() == index; }
        @Override public List<ItemStack> roll(ItemStack in, Random r) { ItemStack s = of.advance(in, r); return s.isEmpty() ? Collections.emptyList() : Collections.singletonList(s); }
    }

    private static NBTTagCompound tag(ItemStack s) { NBTTagCompound t = s.getTagCompound(); return t == null || !t.hasKey(TAG, 10) ? null : t.getCompoundTag(TAG); }
    /** 0..1 */
    public static float progress(ItemStack s) { NBTTagCompound t = tag(s); return t == null ? 0 : t.getFloat("progress"); }
    /** "" = not on the way */
    public static String idOf(ItemStack s) { NBTTagCompound t = tag(s); return t == null ? "" : t.getString("id"); }

    public int total() { return steps.size() * loops; }
    /** steps this item has behind it; -1 = it does not belong here */
    public int done(ItemStack s) {
        if (s.isEmpty()) return -1;
        NBTTagCompound t = tag(s);
        if (t != null) return s.getItem() == between.getItem() && id.equals(t.getString("id")) ? Math.max(0, t.getInteger("step")) : -1;
        return input.apply(s) ? 0 : -1;
    }

    ItemStack advance(ItemStack in, Random r) {
        int n = done(in) + 1;
        if (n >= total()) return result(r);
        ItemStack s = between.copy();
        NBTTagCompound t = new NBTTagCompound();
        t.setString("id", id);
        t.setInteger("step", n);
        t.setFloat("progress", (float) n / total());
        s.setTagInfo(TAG, t);
        return s;
    }

    private float weights() { float f = 0; for (ModernRecipes.Output o : results) f += o.chance; return f; }
    /** 0..1, of the first result */
    public float chance() { return results.get(0).chance / weights(); }
    private ItemStack result(Random r) {
        float n = r.nextFloat() * weights();
        for (ModernRecipes.Output o : results) if ((n -= o.chance) < 0) return o.stack.copy();
        return results.get(0).stack.copy();
    }
}

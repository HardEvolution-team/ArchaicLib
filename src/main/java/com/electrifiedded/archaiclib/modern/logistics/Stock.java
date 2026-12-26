/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraftforge.items.IItemHandler;

import java.util.*;
import java.util.function.Predicate;

/** How much there is of each kind of item. Amounts may be larger than a stack. */
public final class Stock {
    /** so many that nobody counts */
    public static final int ENDLESS = 1_000_000_000;

    public static final class Entry {
        public final ItemStack stack;
        public int count;
        public Entry(ItemStack s, int n) { stack = s; count = n; }
        public Entry(ItemStack s) { this(s, s.getCount()); }
        public Entry copy() { return new Entry(stack, count); }
        public NBTTagCompound write() { NBTTagCompound t = one(stack).writeToNBT(new NBTTagCompound()); t.setInteger("Amount", count); return t; }
        public static Entry read(NBTTagCompound t) { return new Entry(new ItemStack(t), t.getInteger("Amount")); }
        public boolean is(ItemStack s) { return same(stack, s); }
    }

    private final Map<Item, List<Entry>> items = new IdentityHashMap<>();
    /** inventories that were counted */
    public int sources;

    private static ItemStack one(ItemStack s) { if (s.getCount() == 1) return s; s = s.copy(); s.setCount(1); return s; }
    public static boolean same(ItemStack a, ItemStack b) { return a.getItem() == b.getItem() && a.getItemDamage() == b.getItemDamage() && ItemStack.areItemStackTagsEqual(a, b); }

    public void add(ItemStack s) { add(s, s.getCount()); }
    public void add(ItemStack s, int n) {
        if (n == 0 || s.isEmpty()) return;
        List<Entry> l = items.computeIfAbsent(s.getItem(), k -> new ArrayList<>(1));
        for (Entry e : l) if (e.is(s)) { if (e.count < ENDLESS) e.count = (int) Math.min(ENDLESS, (long) e.count + n); return; }
        ItemStack k = s.copy();
        k.setCount(1);
        l.add(new Entry(k, n));
    }
    public void add(Stock o) { for (List<Entry> l : o.items.values()) for (Entry e : l) add(e.stack, e.count); sources += o.sources; }
    public void add(IItemHandler h) { for (int i = 0; i < h.getSlots(); i++) add(h.getStackInSlot(i)); }
    public int count(ItemStack s) { List<Entry> l = items.get(s.getItem()); if (l != null) for (Entry e : l) if (e.is(s)) return e.count; return 0; }
    public int count(Predicate<ItemStack> p) { long n = 0; for (List<Entry> l : items.values()) for (Entry e : l) if (p.test(e.stack)) n += e.count; return (int) Math.min(ENDLESS, n); }
    public boolean remove(ItemStack s) { List<Entry> l = items.get(s.getItem()); return l != null && l.removeIf(e -> e.is(s)); }
    public List<Entry> entries() { List<Entry> r = new ArrayList<>(); for (List<Entry> l : items.values()) r.addAll(l); return r; }
    /** the most first */
    public List<Entry> sorted() { List<Entry> r = entries(); r.sort((a, b) -> Integer.compare(b.count, a.count)); return r; }
    public int total() { long n = 0; for (Entry e : entries()) n += e.count; return (int) Math.min(ENDLESS, n); }
    public boolean isEmpty() { return items.isEmpty(); }
    public Stock copy() { Stock s = new Stock(); s.add(this); return s; }

    public static NBTTagList write(Collection<Entry> l) { NBTTagList r = new NBTTagList(); for (Entry e : l) r.appendTag(e.write()); return r; }
    public static List<Entry> read(NBTTagList l) { List<Entry> r = new ArrayList<>(); for (NBTBase b : l) r.add(Entry.read((NBTTagCompound) b)); return r; }
}

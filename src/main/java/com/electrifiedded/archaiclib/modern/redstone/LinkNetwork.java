/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.redstone;

import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;

/**
 * Redstone without wires: tiles with equal keys in one world share the strongest signal of the senders within reach.
 * A tile calls {@link #join} in its first server tick, {@link #leave} when it goes (invalid, unloaded, before its key
 * changes) and {@link #changed} when it sends something else.
 */
public final class LinkNetwork {
    private LinkNetwork() {}

    /** Implemented by a tile, or by something that says where it is. */
    public interface Member {
        default World linkWorld() { return ((TileEntity) this).getWorld(); }
        default BlockPos linkSpot() { return ((TileEntity) this).getPos(); }
        Object linkKey();
        /** 0..15; 0 for one that only listens */
        int linkSends();
        boolean linkListens();
        void linkReceives(int power);
    }

    /** blocks */
    public static int range = 256;
    private static final Map<World, Map<Object, Set<Member>>> WORLDS = new WeakHashMap<>();

    /** by item, variant and leather colour; other data does not count */
    public static Object key(ItemStack a, ItemStack b) { return Arrays.asList(kind(a), kind(b)); }
    private static Object kind(ItemStack s) {
        if (s.isEmpty()) return "";
        int dye = s.getItem() instanceof ItemArmor && ((ItemArmor) s.getItem()).hasColor(s) ? ((ItemArmor) s.getItem()).getColor(s) : -1;
        return Arrays.asList(s.getItem().getRegistryName(), s.getHasSubtypes() ? s.getMetadata() : 0, dye);
    }

    private static World world(Member m) { return m.linkWorld(); }
    private static boolean near(Member a, Member b) { return a == b || a.linkSpot().distanceSq(b.linkSpot()) < (double) range * range; }

    public static void join(Member m) {
        WORLDS.computeIfAbsent(world(m), w -> new HashMap<>()).computeIfAbsent(m.linkKey(), k -> new LinkedHashSet<>()).add(m);
        changed(m);
    }

    public static void leave(Member m) {
        Map<Object, Set<Member>> w = WORLDS.get(world(m));
        Set<Member> l = w == null ? null : w.get(m.linkKey());
        if (l == null || !l.remove(m)) return;
        if (l.isEmpty()) w.remove(m.linkKey());
        else tell(l, m);
    }

    public static void changed(Member m) {
        Map<Object, Set<Member>> w = WORLDS.get(world(m));
        Set<Member> l = w == null ? null : w.get(m.linkKey());
        if (l != null) tell(l, m);
    }

    /** does anything loaded send on this? */
    public static boolean powered(Object key) { for (Map<Object, Set<Member>> w : WORLDS.values()) for (Member m : w.getOrDefault(key, Collections.emptySet())) if (m.linkSends() > 0) return true; return false; }

    private static void tell(Set<Member> l, Member from) {
        List<Member> senders = new ArrayList<>();
        for (Member o : l) if (o.linkSends() > 0) senders.add(o);
        // each listener by what reaches it, not by what reaches the one that changed
        for (Member o : l) {
            if (!o.linkListens() || !near(o, from)) continue;
            int p = 0;
            for (Member s : senders) if (s != o && near(o, s)) p = Math.max(p, s.linkSends());
            o.linkReceives(p);
        }
    }
}

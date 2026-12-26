/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.redstone;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.*;

/** Players that send to a {@link LinkNetwork} for as long as they hold a key; each press has to be repeated within 30 ticks. */
public final class HandSenders {
    private HandSenders() {}
    private static final int LASTS = 30;
    private static final Map<World, Map<UUID, Map<Object, Sender>>> ALL = new WeakHashMap<>();

    private static final class Sender implements LinkNetwork.Member {
        final World world;
        final Object key;
        BlockPos pos;
        int left = LASTS;
        Sender(World w, BlockPos p, Object k) { world = w; pos = p; key = k; }
        @Override public World linkWorld() { return world; }
        @Override public BlockPos linkSpot() { return pos; }
        @Override public Object linkKey() { return key; }
        @Override public int linkSends() { return left > 0 ? 15 : 0; }
        @Override public boolean linkListens() { return false; }
        @Override public void linkReceives(int p) {}
    }

    /** server */
    public static synchronized void press(EntityPlayer p, BlockPos at, Object key, boolean on) {
        if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(HandSenders.class);
        Map<Object, Sender> m = ALL.computeIfAbsent(p.world, w -> new HashMap<>()).computeIfAbsent(p.getUniqueID(), u -> new HashMap<>());
        Sender s = m.get(key);
        if (!on) { if (s != null) s.left = 0; return; }
        if (s != null) { s.left = LASTS; s.pos = at; return; }
        m.put(key, s = new Sender(p.world, at, key));
        LinkNetwork.join(s);
    }

    @SubscribeEvent
    public static void tick(TickEvent.WorldTickEvent e) {
        Map<UUID, Map<Object, Sender>> m = e.phase == TickEvent.Phase.END ? ALL.get(e.world) : null;
        if (m == null) return;
        m.values().removeIf(k -> { k.values().removeIf(s -> { if (--s.left > 0) return false; s.left = 0; LinkNetwork.leave(s); return true; }); return k.isEmpty(); });
    }
}

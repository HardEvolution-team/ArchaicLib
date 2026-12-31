package com.electrifiedded.archaiclib.flux.core;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers who recently sent how much to whom. Pipes that both accept and emit, such as an EnderIO conduit next
 * to a buffering Cyclic cable, would otherwise hand the same packet back and forth forever and starve everything
 * behind them. Only the amount just received may not go back; a block with more than that can still send the rest.
 */
public final class Backflow {
    private static final Map<World, Backflow> WORLDS = Collections.synchronizedMap(new WeakHashMap<>());

    public static Backflow of(World world) { return WORLDS.computeIfAbsent(world, w -> new Backflow()); }

    static final int MEMORY = 15;
    private static final int CLEANUP_SIZE = 256;

    private record Pair(BlockPos from, BlockPos to) {}

    /** The largest amount moved in one tick, and the running total of the latest tick. */
    private record Flow(long peak, long peakTick, long total, long tick) {}

    private final Map<Pair, Flow> flows = new ConcurrentHashMap<>();
    private long cleaned;

    public void sent(BlockPos from, BlockPos to, long amount, long now) {
        flows.merge(new Pair(from.toImmutable(), to.toImmutable()), new Flow(amount, now, amount, now), (old, add) -> {
            long total = old.tick == now ? old.total + amount : amount;
            if (total < 0) total = Long.MAX_VALUE;
            return total >= old.peak || expired(old.peakTick, now) ? new Flow(total, now, total, now) : new Flow(old.peak, old.peakTick, total, now);
        });
        if (flows.size() > CLEANUP_SIZE && expired(cleaned, now)) {
            cleaned = now;
            flows.values().removeIf(f -> expired(f.tick, now));
        }
    }

    /** The most that went this way in one tick lately. */
    public long recent(BlockPos from, BlockPos to, long now) {
        Flow flow = flows.get(new Pair(from, to));
        if (flow == null) return 0;
        return !expired(flow.peakTick, now) ? flow.peak : !expired(flow.tick, now) ? flow.total : 0;
    }

    // Also when the clock was set back.
    private static boolean expired(long tick, long now) { return now < tick || now - tick > MEMORY; }
}

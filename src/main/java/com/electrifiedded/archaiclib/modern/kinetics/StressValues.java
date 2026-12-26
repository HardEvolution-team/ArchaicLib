/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.block.Block;

import java.util.IdentityHashMap;
import java.util.Map;

/** Stress units per rpm: what a block takes from the network (impact) or gives to it (capacity). */
public final class StressValues {
    private StressValues() {}
    private static final Map<Block, Float> IMPACT = new IdentityHashMap<>(), CAPACITY = new IdentityHashMap<>();

    public static void impact(Block b, float su) { IMPACT.put(b, su); }
    public static void capacity(Block b, float su) { CAPACITY.put(b, su); }
    public static float impactOf(Block b) { return IMPACT.getOrDefault(b, 0f); }
    public static float capacityOf(Block b) { return CAPACITY.getOrDefault(b, 0f); }
}

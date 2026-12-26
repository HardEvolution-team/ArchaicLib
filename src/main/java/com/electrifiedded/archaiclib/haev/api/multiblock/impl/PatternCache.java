package com.electrifiedded.archaiclib.haev.api.multiblock.impl;

import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Per-controller-class cache of built {@link Pattern}s. Patterns are immutable, so all
 * instances of a controller share one definition, built lazily exactly once
 * (requirement §1.1: reused pattern structures, no rebuild per tick / per TE).
 */
public final class PatternCache {

    private static final ConcurrentHashMap<Class<?>, List<Pattern>> CACHE = new ConcurrentHashMap<>();

    private PatternCache() {}

    public static List<Pattern> get(Class<?> controllerClass, Supplier<List<Pattern>> builder) {
        return CACHE.computeIfAbsent(controllerClass, k -> builder.get());
    }

    /** Drop cached patterns (e.g. after a reload that changes block registration). */
    public static void invalidate() {
        CACHE.clear();
    }
}

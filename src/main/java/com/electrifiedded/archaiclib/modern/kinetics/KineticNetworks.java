/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** All rotation networks of the loaded worlds (server thread only). */
public final class KineticNetworks {
    private KineticNetworks() {}
    private static final Map<World, Map<Long, KineticNetwork>> ALL = new WeakHashMap<>();

    static KineticNetwork getOrCreate(World w, long id) {
        return ALL.computeIfAbsent(w, k -> new HashMap<>()).computeIfAbsent(id, KineticNetwork::new);
    }

    @Nullable
    public static KineticNetwork get(World w, long id) {
        Map<Long, KineticNetwork> m = ALL.get(w);
        return m == null ? null : m.get(id);
    }

    static void dropIfEmpty(World w, KineticNetwork n) {
        Map<Long, KineticNetwork> m = ALL.get(w);
        if (m != null && n.isEmpty()) m.remove(n.id, n);
    }
}

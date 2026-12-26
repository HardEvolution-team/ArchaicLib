package com.electrifiedded.archaiclib.haev.api.ree.part;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All known {@link PartDefinition}s by id. Built-in parts register once at startup; data-driven ones
 * (JSON schematics) can be replaced or removed at runtime, so access is synchronized (in single
 * player the client and integrated server share this registry).
 */
public final class PartRegistry {

    private static final Map<String, PartDefinition> BY_ID = new LinkedHashMap<>();

    private PartRegistry() {}

    public static synchronized <T extends PartDefinition> T register(T def) {
        if (BY_ID.putIfAbsent(def.id(), def) != null) {
            throw new IllegalStateException("duplicate part id " + def.id());
        }
        return def;
    }

    /** Register, replacing any existing definition with the same id. */
    public static synchronized <T extends PartDefinition> T registerOrReplace(T def) {
        BY_ID.put(def.id(), def);
        return def;
    }

    public static synchronized PartDefinition remove(String id) { return BY_ID.remove(id); }

    public static synchronized PartDefinition get(String id) { return BY_ID.get(id); }

    public static synchronized List<PartDefinition> all() {
        return Collections.unmodifiableList(new ArrayList<>(BY_ID.values()));
    }
}

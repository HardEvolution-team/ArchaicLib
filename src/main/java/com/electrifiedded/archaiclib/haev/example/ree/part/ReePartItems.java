package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;

import java.util.LinkedHashMap;
import java.util.Map;

/** Part definition → its item, filled during item registration. */
public final class ReePartItems {

    private static final Map<String, ItemPart> BY_DEF = new LinkedHashMap<>();

    private ReePartItems() {}

    public static ItemPart create(PartDefinition def) {
        ItemPart item = new ItemPart(def);
        BY_DEF.put(def.id(), item);
        return item;
    }

    public static ItemPart itemFor(PartDefinition def) { return BY_DEF.get(def.id()); }

    public static Iterable<ItemPart> all() { return BY_DEF.values(); }
}

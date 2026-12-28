/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Stress balance of one connected group of parts. Parts in unloaded chunks stay accounted for by the totals they had
 * ({@link #unload}); reading them never loads a chunk.
 */
public final class KineticNetwork {
    public final long id;
    private final Map<TileKinetic, Float> members = new LinkedHashMap<>(), sources = new LinkedHashMap<>();
    private float awayCapacity, awayStress, capacity, stress;
    private int awayMembers;
    boolean initialized;
    /** a part came, went or changed its speed since the last {@link #update} */
    boolean dirty = true;

    KineticNetwork(long id) { this.id = id; }

    /** totals saved in the first part that loads */
    void restore(float capacity, float stress, int size) {
        awayCapacity = capacity;
        awayStress = stress;
        awayMembers = size;
        initialized = true;
        this.capacity = capacity;
        this.stress = stress;
    }

    /** a saved part came back: its share moves from the "away" totals to the live ones */
    void load(TileKinetic t, float savedCapacity, float savedImpact) {
        if (members.containsKey(t)) return;
        dirty = true;
        if (t.isGenerator()) {
            awayCapacity = Math.max(0, awayCapacity - savedCapacity * Math.abs(t.generatedSpeed()));
            sources.put(t, t.stressCapacity());
        }
        awayStress = Math.max(0, awayStress - savedImpact * Math.abs(t.theoreticalSpeed()));
        members.put(t, t.stressImpact());
        awayMembers = Math.max(0, awayMembers - 1);
    }

    /** the chunk of a part unloads: keep its share */
    void unload(TileKinetic t) {
        Float impact = members.remove(t);
        if (impact == null) return;
        awayStress += impact * Math.abs(t.theoreticalSpeed());
        Float cap = sources.remove(t);
        if (cap != null) awayCapacity += cap * Math.abs(t.generatedSpeed());
        awayMembers++;
        // it may have been the one to add up
        if (dirty && !members.isEmpty()) members.keySet().iterator().next().networkDirty = true;
    }

    void add(TileKinetic t) {
        if (members.containsKey(t)) return;
        dirty = true;
        if (t.isGenerator()) sources.put(t, t.stressCapacity());
        members.put(t, t.stressImpact());
        t.networkState(capacity, stress, size());
        t.networkDirty = true;
    }

    void remove(TileKinetic t) {
        if (members.remove(t) == null) return;
        dirty = true;
        sources.remove(t);
        t.networkState(0, 0, 0);
        if (!members.isEmpty()) members.keySet().iterator().next().networkDirty = true;
    }

    boolean isEmpty() { return members.isEmpty(); }

    public void setCapacity(TileKinetic t, float su) { sources.put(t, su); update(); }
    public void setImpact(TileKinetic t, float su) { members.put(t, su); update(); }

    /** many parts ask in the tick they are placed in; one sum is enough for all */
    void updateIfDirty() { if (dirty) update(); }

    public void update() {
        dirty = false;
        float c = awayCapacity, s = awayStress;
        for (Map.Entry<TileKinetic, Float> e : sources.entrySet()) c += e.getValue() * Math.abs(e.getKey().generatedSpeed());
        for (Map.Entry<TileKinetic, Float> e : members.entrySet()) s += e.getValue() * Math.abs(e.getKey().theoreticalSpeed());
        if (c == capacity && s == stress) return;
        capacity = c;
        stress = s;
        for (TileKinetic t : new ArrayList<>(members.keySet())) t.networkState(capacity, stress, size());
    }

    public float capacity() { return capacity; }
    public float stress() { return stress; }
    public int size() { return awayMembers + members.size(); }
}

package com.electrifiedded.archaiclib.haev.api.ree.wire;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All {@link WireSpan}s of one dimension, indexed by id, by node key and by block. Free nodes (ends in
 * mid-air or against a block) are allocated here. Persisted with the wire data.
 */
public final class SpanStore {

    private final Map<Integer, WireSpan> byId = new LinkedHashMap<>();
    private final Map<Long, List<Integer>> byNode = new HashMap<>();
    private final Map<Long, List<Integer>> byBlock = new HashMap<>();
    private int nextId = 1;
    private int nextNode = 1;

    public Collection<WireSpan> all() { return Collections.unmodifiableCollection(byId.values()); }

    public int size() { return byId.size(); }

    public WireSpan get(int id) { return byId.get(id); }

    /** A fresh free-node key (mid-air / block-face anchor). */
    public long newFreeKey() { return WireSpan.freeKey(nextNode++); }

    public WireSpan add(long keyA, double[] a, long keyB, double[] b, int material, boolean bare, double sagM) {
        if (keyA == keyB) return null;
        for (WireSpan s : at(keyA)) if (s.other(keyA) == keyB) return null; // duplicate
        WireSpan s = new WireSpan(nextId++, keyA, keyB, a[0], a[1], a[2], b[0], b[1], b[2], material, bare, sagM);
        index(s);
        return s;
    }

    /** Legacy: a span between two cell centres. */
    public WireSpan add(long keyA, long keyB, int material, boolean bare, double sagM) {
        return add(keyA, WireSpan.centre(keyA), keyB, WireSpan.centre(keyB), material, bare, sagM);
    }

    public WireSpan remove(int id) {
        WireSpan s = byId.remove(id);
        if (s == null) return null;
        unindex(byNode, s.keyA(), id);
        unindex(byNode, s.keyB(), id);
        for (long b : blocks(s)) unindex(byBlock, b, id);
        return s;
    }

    /** Replace a span's properties in place (same id, same ends). */
    public void replace(WireSpan s) {
        if (!byId.containsKey(s.id())) return;
        remove(s.id());
        index(s);
    }

    /**
     * Cut a span at parameter t into two spans meeting at a new free node; returns that node's key
     * (or the existing end key if t is at an end).
     */
    public long split(int id, double t) {
        WireSpan s = byId.get(id);
        if (s == null) return Long.MIN_VALUE;
        if (t <= 0.02) return s.keyA();
        if (t >= 0.98) return s.keyB();
        double[] m = s.pointAt(t);
        long key = newFreeKey();
        remove(id);
        double lenA = Math.sqrt(sq(m[0] - s.ax()) + sq(m[1] - s.ay()) + sq(m[2] - s.az()));
        double lenB = Math.sqrt(sq(m[0] - s.bx()) + sq(m[1] - s.by()) + sq(m[2] - s.bz()));
        double sag = s.sagM();
        add(s.keyA(), s.a(), key, m, s.material(), s.bare(), sag * t * t * (lenA > 0 ? 1 : 0));
        add(key, m, s.keyB(), s.b(), s.material(), s.bare(), sag * (1 - t) * (1 - t) * (lenB > 0 ? 1 : 0));
        return key;
    }

    /** Spans anchored at a node key. */
    public List<WireSpan> at(long key) { return resolve(byNode.get(key)); }

    /** Exact position of a node, or null if no span uses it. */
    public double[] nodePos(long key) {
        List<WireSpan> l = at(key);
        return l.isEmpty() ? null : l.get(0).end(key);
    }

    /** Spans with an end in a block. */
    public List<WireSpan> atBlock(long blockPos) { return resolve(byBlock.get(blockPos)); }

    private List<WireSpan> resolve(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        List<WireSpan> out = new ArrayList<>(ids.size());
        for (int id : ids) { WireSpan s = byId.get(id); if (s != null) out.add(s); }
        return out;
    }

    private static long[] blocks(WireSpan s) {
        long a = new BlockPos(Math.floor(s.ax()), Math.floor(s.ay()), Math.floor(s.az())).toLong();
        long b = new BlockPos(Math.floor(s.bx()), Math.floor(s.by()), Math.floor(s.bz())).toLong();
        return a == b ? new long[]{a} : new long[]{a, b};
    }

    private void index(WireSpan s) {
        byId.put(s.id(), s);
        byNode.computeIfAbsent(s.keyA(), k -> new ArrayList<>()).add(s.id());
        byNode.computeIfAbsent(s.keyB(), k -> new ArrayList<>()).add(s.id());
        for (long b : blocks(s)) byBlock.computeIfAbsent(b, k -> new ArrayList<>()).add(s.id());
        nextId = Math.max(nextId, s.id() + 1);
        if (WireSpan.isFree(s.keyA())) nextNode = Math.max(nextNode, WireSpan.freeId(s.keyA()) + 1);
        if (WireSpan.isFree(s.keyB())) nextNode = Math.max(nextNode, WireSpan.freeId(s.keyB()) + 1);
    }

    private static void unindex(Map<Long, List<Integer>> m, long key, int id) {
        List<Integer> l = m.get(key);
        if (l == null) return;
        l.remove(Integer.valueOf(id));
        if (l.isEmpty()) m.remove(key);
    }

    /** Replace everything (client mirror). */
    public void replaceAll(Collection<WireSpan> spans) {
        byId.clear(); byNode.clear(); byBlock.clear();
        for (WireSpan s : spans) index(s);
    }

    public void writeToNBT(NBTTagCompound nbt) {
        NBTTagList list = new NBTTagList();
        for (WireSpan s : byId.values()) list.appendTag(write(s));
        nbt.setTag("Spans", list);
        nbt.setInteger("SpanNext", nextId);
        nbt.setInteger("SpanNode", nextNode);
    }

    public void readFromNBT(NBTTagCompound nbt) {
        byId.clear(); byNode.clear(); byBlock.clear();
        NBTTagList list = nbt.getTagList("Spans", 10);
        for (int i = 0; i < list.tagCount(); i++) index(read(list.getCompoundTagAt(i)));
        nextId = Math.max(nextId, nbt.getInteger("SpanNext"));
        nextNode = Math.max(nextNode, nbt.getInteger("SpanNode"));
    }

    public static NBTTagCompound write(WireSpan s) {
        NBTTagCompound t = new NBTTagCompound();
        t.setInteger("id", s.id());
        t.setLong("a", s.keyA());
        t.setLong("b", s.keyB());
        t.setDouble("ax", s.ax()); t.setDouble("ay", s.ay()); t.setDouble("az", s.az());
        t.setDouble("bx", s.bx()); t.setDouble("by", s.by()); t.setDouble("bz", s.bz());
        t.setByte("m", (byte) s.material());
        t.setBoolean("bare", s.bare());
        t.setFloat("sag", (float) s.sagM());
        return t;
    }

    public static WireSpan read(NBTTagCompound t) {
        if (!t.hasKey("ax")) {
            return WireSpan.between(t.getInteger("id"), t.getLong("a"), t.getLong("b"), t.getByte("m"),
                    t.getBoolean("bare"), t.getFloat("sag"));
        }
        return new WireSpan(t.getInteger("id"), t.getLong("a"), t.getLong("b"),
                t.getDouble("ax"), t.getDouble("ay"), t.getDouble("az"),
                t.getDouble("bx"), t.getDouble("by"), t.getDouble("bz"),
                t.getByte("m"), t.getBoolean("bare"), t.getFloat("sag"));
    }

    private static double sq(double v) { return v * v; }
}

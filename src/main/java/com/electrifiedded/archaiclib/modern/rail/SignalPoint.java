/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.rail;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** Signals at one place of a way, for one or both directions; index 0 = seen from the second node. */
public final class SignalPoint extends EdgePoint {
    public enum State { RED, YELLOW, GREEN, INVALID }
    /** a tile that shows one of the sides */
    public interface Lamp { boolean lampPowered(); boolean lampCross(); }
    static { register("signal", SignalPoint.class, SignalPoint::new); }
    static void init() {}

    public final List<Map<BlockPos, Boolean>> tiles = Arrays.asList(new LinkedHashMap<>(), new LinkedHashMap<>());
    public final boolean[] cross = new boolean[2];
    final UUID[] groups = new UUID[2];
    final boolean[] update = {true, true};
    public final State[] states = {State.INVALID, State.INVALID};
    private int dim;
    @SuppressWarnings("unchecked") private final Map<UUID, Integer>[] chain = new Map[2];

    public int side(RailGraph.Node n) { return primary(n) ? 0 : 1; }
    @Nullable public UUID groupOf(RailGraph.Node n) { return groups[side(n)]; }
    @Nullable public UUID group(int side) { return groups[side]; }
    @Override public boolean shared() { return true; }
    @Override public boolean besides(Class<? extends EdgePoint> o, boolean front) { return o == SignalPoint.class; }
    @Override public boolean passable(RailGraph.Node n) { return !tiles.get(side(n)).isEmpty(); }
    @Override
    public void tileAdded(TileEntity t, boolean front) {
        int i = front ? 0 : 1;
        dim = t.getWorld().provider.getDimension();
        Lamp l = (Lamp) t;
        if (tiles.get(i).isEmpty()) cross[i] = l.lampCross();
        tiles.get(i).put(t.getPos(), l.lampPowered());
    }
    @Override public void tileGone(BlockPos p, boolean front) { for (Map<BlockPos, Boolean> m : tiles) m.remove(p); if (tiles.get(0).isEmpty() && tiles.get(1).isEmpty()) drop(); }
    public void power(BlockPos p, boolean on) { for (Map<BlockPos, Boolean> m : tiles) m.computeIfPresent(p, (k, v) -> on); }
    public int sideOf(BlockPos p) { return tiles.get(0).containsKey(p) ? 0 : tiles.get(1).containsKey(p) ? 1 : -1; }
    /** 0 = another tile draws it, 1 = one side, 2 = both sides */
    public int overlay(BlockPos p) { for (int i = 0; i < 2; i++) for (BlockPos q : tiles.get(i).keySet()) return !q.equals(p) ? 0 : tiles.get(1 - i).isEmpty() ? 1 : 2; return 0; }
    public void cycle(BlockPos p) { int i = sideOf(p); if (i >= 0) { cross[i] ^= true; chain[i] = null; rails.markDirty(); } }
    @Override void lost() { for (Map<BlockPos, Boolean> m : tiles) for (BlockPos p : m.keySet()) lostAt(dim, p); for (UUID g : groups) if (g != null) rails.groups.remove(g); }
    public boolean forced(int side) { return tiles.get(side).containsValue(true); }
    public boolean forced(RailGraph.Node n) { return forced(side(n)); }

    private void group(int side, @Nullable UUID id) {
        UUID was = groups[side], o = groups[1 - side];
        groups[side] = id;
        SignalGroup g = o == null ? null : rails.groups.get(o), h = id == null ? null : rails.groups.get(id);
        if (g != null) { if (was != null) g.beside.remove(was); if (id != null) g.beside.add(id); }
        if (h != null && o != null) h.beside.add(o);
    }

    @Override
    protected void tick(RailGraph g, boolean before) {
        for (int i = 0; i < 2; i++) {
            if (before) { if (update[i]) { update[i] = false; spread(g, i); chain[i] = null; } continue; }
            if (tiles.get(i).isEmpty()) continue;
            SignalGroup s = groups[i] == null || groups[i].equals(groups[1 - i]) ? null : rails.groups.get(groups[i]);
            states[i] = s == null ? State.INVALID : forced(i) || s.taken(this) ? State.RED : chained(g, i);
        }
    }
    private State chained(RailGraph g, int i) {
        if (!cross[i]) return State.GREEN;
        if (chain[i] == null) { Map<UUID, Integer> m = new HashMap<>(); walk(g, i, (n, s) -> { m.put(s.id, 1 - s.side(n)); return false; }, e -> false, true); chain[i] = m; }
        boolean all = true, none = true;
        for (Map.Entry<UUID, Integer> e : chain[i].entrySet()) {
            SignalPoint s = g.point(SignalPoint.class, e.getKey());
            if (s == null) { chain[i] = null; return State.INVALID; }
            if (s.tiles.get(e.getValue()).isEmpty()) continue;
            State o = s.states[e.getValue()];
            all &= o == State.GREEN || o == State.INVALID;
            none &= o == State.RED;
        }
        return all ? State.GREEN : none ? State.RED : State.YELLOW;
    }

    // ---- sections ----

    private void spread(RailGraph g, int side) {
        SignalGroup s = new SignalGroup(rails, UUID.randomUUID());
        rails.groups.put(s.id, s);
        group(side, s.id);
        walk(g, side, (n, o) -> {
            int i = o.side(n);
            if (o.groups[i] != null && !o.groups[i].equals(s.id)) rails.groups.remove(o.groups[i]);
            o.group(i, s.id);
            o.update[i] = false;
            o.chain[i] = null;
            return true;
        }, e -> { if (e.group != null && !e.group.equals(s.id)) rails.groups.remove(e.group); e.group(g, s.id); return true; }, false);
        s.recolor();
        rails.markDirty();
    }
    @Override
    public void removed(RailGraph g) {
        for (int i = 0; i < 2; i++) {
            if (groups[i] != null) rails.groups.remove(groups[i]);
            walk(g, i, (n, s) -> { s.update[s.side(n)] = true; return false; }, e -> { if (e.group == null) return false; e.group(g, RailGraph.NONE); return true; }, false);
        }
    }
    static void newNode(RailGraph g, RailGraph.Node n) { walk(g, new ArrayDeque<>(Collections.singleton(new RailGraph.Node[]{n, null})), (m, s) -> { s.update[s.side(m)] = true; return false; }, e -> { if (e.group == null) return false; e.group(g, RailGraph.NONE); return true; }, false); }

    private void walk(RailGraph g, int side, BiPredicate<RailGraph.Node, SignalPoint> found, Predicate<RailGraph.Edge> free, boolean collect) {
        RailGraph.Node a = g.node(edge[side]), b = g.node(edge[1 - side]);
        RailGraph.Edge e = g.edge(a, b), o = g.edge(b, a);
        if (e == null || o == null) return;
        if (!collect) { rails.changed(g, e, o); e.again(g); }
        SignalPoint near = e.next(SignalPoint.class, on(e));
        if (near == this) near = null;
        if (near != null) { if (found.test(a, near)) e.again(g); return; }
        walk(g, new ArrayDeque<>(Collections.singleton(new RailGraph.Node[]{b, a})), found, free, collect);
    }
    private static void walk(RailGraph g, Deque<RailGraph.Node[]> open, BiPredicate<RailGraph.Node, SignalPoint> found, Predicate<RailGraph.Edge> free, boolean collect) {
        Set<RailGraph.Edge> seen = new HashSet<>();
        while (!open.isEmpty()) {
            RailGraph.Node[] c = open.poll();
            next: for (Map.Entry<RailGraph.Node, RailGraph.Edge> x : g.from(c[0]).entrySet()) {
                RailGraph.Edge e = x.getValue(), o = g.edge(x.getKey(), c[0]);
                if (x.getKey() == c[1] || o == null || !seen.add(e)) continue;
                if (collect && c[1] != null && !g.edge(c[1], c[0]).leadsTo(e)) continue;
                seen.add(o);
                for (RailGraph.Edge d : new RailGraph.Edge[]{e, o}) {
                    if (d.group != null) { if (free.test(d)) g.rails.changed(g, d); continue; }
                    SignalPoint s = d.next(SignalPoint.class, 0);
                    // the nearest one from here is the last on the way back
                    if (d == o) for (EdgePoint p : o.points) if (p instanceof SignalPoint) s = (SignalPoint) p;
                    if (s == null) continue;
                    if (found.test(c[0], s)) { g.rails.changed(g, e, o); d.again(g); }
                    continue next;
                }
                open.add(new RailGraph.Node[]{x.getKey(), c[0]});
            }
        }
    }

    @Override protected void readKept(NBTTagCompound t) { cross[0] = t.getBoolean("Cross0"); cross[1] = t.getBoolean("Cross1"); }
    @Override
    protected void read(NBTTagCompound t) {
        super.read(t);
        dim = t.getInteger("Dim");
        for (int i = 0; i < 2; i++) {
            for (NBTBase b : t.getTagList("Tiles" + i, 10)) tiles.get(i).put(BlockPos.fromLong(((NBTTagCompound) b).getLong("Pos")), ((NBTTagCompound) b).getBoolean("On"));
            groups[i] = t.hasUniqueId("Group" + i) ? t.getUniqueId("Group" + i) : null;
            update[i] = t.getBoolean("Update" + i);
            states[i] = State.values()[t.getInteger("State" + i) & 3];
        }
    }
    @Override
    protected void write(NBTTagCompound t) {
        super.write(t);
        t.setInteger("Dim", dim);
        for (int i = 0; i < 2; i++) {
            NBTTagList l = new NBTTagList();
            for (Map.Entry<BlockPos, Boolean> e : tiles.get(i).entrySet()) { NBTTagCompound n = new NBTTagCompound(); n.setLong("Pos", e.getKey().toLong()); n.setBoolean("On", e.getValue()); l.appendTag(n); }
            t.setTag("Tiles" + i, l);
            if (groups[i] != null) t.setUniqueId("Group" + i, groups[i]);
            t.setBoolean("Update" + i, update[i]);
            t.setBoolean("Cross" + i, cross[i]);
            t.setInteger("State" + i, states[i].ordinal());
        }
    }
}

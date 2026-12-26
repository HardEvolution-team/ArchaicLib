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

/** All rails, sections and trains of a world; lives on the server and is saved with the overworld. */
public final class Railways extends net.minecraft.world.storage.WorldSavedData {
    private static final String NAME = "archaiclib_railways";
    /** makes trains from what they wrote */
    public static BiFunction<Railways, NBTTagCompound, Rider> loader;
    @Nullable private static Railways now;
    private static World nowIn;

    public final Map<UUID, RailGraph> graphs = new LinkedHashMap<>();
    public final Map<UUID, SignalGroup> groups = new LinkedHashMap<>();
    public final Map<UUID, Rider> riders = new LinkedHashMap<>();
    @Nullable private NBTTagList saved;
    public Railways(String n) { super(n); }

    /** null on a client */
    @Nullable
    public static Railways of(@Nullable World w) {
        if (w == null || w.isRemote || w.getMinecraftServer() == null) return null;
        World o = w.getMinecraftServer().getWorld(0);
        if (o == null) return null;
        if (now != null && nowIn == o) return now;
        SignalPoint.init();
        Railways r = (Railways) o.getMapStorage().getOrLoadData(Railways.class, NAME);
        if (r == null) o.getMapStorage().setData(NAME, r = new Railways(NAME));
        nowIn = o;
        now = r;
        r.load();
        return r;
    }
    public static void stopped() { now = null; nowIn = null; }
    private void load() {
        if (saved == null || loader == null) return;
        for (NBTBase b : saved) { Rider r = loader.apply(this, (NBTTagCompound) b); if (r != null) riders.put(r.riderId(), r); }
        saved = null;
    }

    @Nullable public RailGraph graph(@Nullable UUID id) { return id == null ? null : graphs.get(id); }
    @Nullable public RailGraph graph(RailSpot s) { for (RailGraph g : graphs.values()) if (g.nodes.containsKey(s)) return g; return null; }
    List<RailGraph> graphsAt(RailSpot s) { List<RailGraph> l = new ArrayList<>(); for (RailGraph g : graphs.values()) if (g.nodes.containsKey(s)) l.add(g); return l; }
    void put(RailGraph g) { groups.put(g.id, new SignalGroup(this, g.id)); graphs.put(g.id, g); markDirty(); }
    void drop(RailGraph g) { groups.remove(g.id); graphs.remove(g.id); markDirty(); }
    void changed(RailGraph g, RailGraph.Edge... l) { for (Rider r : riders.values()) if (r.graph() == g) for (RailGraph.Edge e : l) r.changed(e); }
    public void add(Rider r) { riders.put(r.riderId(), r); markDirty(); }
    public void remove(UUID id) { riders.remove(id); markDirty(); }

    /** once a tick */
    private long time;
    /** ticks since it was loaded */
    public long time() { return time; }
    public void tick() {
        time++;
        for (SignalGroup g : groups.values()) { g.riders.clear(); g.reserved = null; }
        for (RailGraph g : new ArrayList<>(graphs.values())) { for (EdgePoint p : new ArrayList<>(g.points.values())) p.tick(g, true); g.resolve(); }
        List<Rider> l = new ArrayList<>();
        for (Rider r : riders.values()) if (r.waits()) l.add(r);
        for (Rider r : riders.values()) if (!r.waits()) l.add(r);
        for (Rider r : l) r.before();
        for (Rider r : l) if (riders.containsKey(r.riderId())) r.drive();
        if (riders.values().removeIf(Rider::gone) || !l.isEmpty()) markDirty();
        for (RailGraph g : new ArrayList<>(graphs.values())) for (EdgePoint p : new ArrayList<>(g.points.values())) p.tick(g, false);
    }

    // ---- rails come and go ----

    public void railGone(World w, BlockPos pos, List<RailSpot.Found> ends) {
        Set<BlockPos> near = new LinkedHashSet<>();
        for (RailSpot s : ends) {
            for (RailGraph g : graphsAt(s)) { g.remove(s); if (g.isEmpty()) drop(g); }
            if (s.dim == w.provider.getDimension()) near.addAll(s.around());
        }
        Set<RailGraph> again = new LinkedHashSet<>();
        for (BlockPos p : near) if (!p.equals(pos)) { RailGraph g = railAdded(w, p); if (g != null) again.add(g); }
        for (RailGraph g : again) if (graphs.get(g.id) == g) for (RailGraph n : g.split()) put(n);
        markDirty();
    }
    private static final class Step { final RailSpot.Found parent, before, at; Step(RailSpot.Found p, RailSpot.Found b, RailSpot.Found a) { parent = p; before = b; at = a; } }

    @Nullable
    public RailGraph railAdded(World w, BlockPos pos) {
        if (IRail.at(w, pos) == null) return null;
        // 1. the nodes that are reached first go, with them the ways through here
        Set<RailGraph> found = new LinkedHashSet<>();
        Set<RailSpot> seen = new HashSet<>();
        Deque<Step> open = new ArrayDeque<>();
        for (RailSpot.Found s : IRail.ends(w, pos, false, null)) open.add(new Step(null, null, s));
        for (int n = 0; n < 1000 && !open.isEmpty(); n++) {
            Step s = open.poll();
            List<RailGraph> l = graphsAt(s.at);
            for (RailGraph g : l) { g.remove(s.at); found.add(g); }
            if (!l.isEmpty()) continue;
            for (RailSpot.Found e : IRail.walk(w, s.at, false)) if (!e.equals(s.before) && seen.add(e)) open.add(new Step(null, s.at, e));
        }
        RailGraph graph = null;
        for (RailGraph g : found) {
            if (graph == null) { graph = g; continue; }
            // the one with more rails stays
            RailGraph from = g.nodes.size() > graph.nodes.size() ? graph : g;
            if (from == graph) graph = g;
            from.moveTo(graph);
            drop(from);
        }
        if (graph == null) put(graph = new RailGraph(this, UUID.randomUUID()));
        // 2. some node to start from
        open.clear();
        seen.clear();
        RailSpot.Found start = null;
        for (RailSpot.Found s : IRail.ends(w, pos, true, null)) { open.add(new Step(null, null, s)); }
        RailSpot.Found any = open.isEmpty() ? null : open.peek().at;
        for (int n = 0; n < 1000 && !open.isEmpty(); n++) {
            Step s = open.poll();
            List<RailSpot.Found> l = IRail.walk(w, s.at, false);
            l.remove(s.before);
            if (isNode(s.at, l, s.before == null)) { start = s.at; break; }
            for (RailSpot.Found e : l) if (seen.add(e)) open.add(new Step(null, s.at, e));
        }
        // a ring without any bend or crossing cannot be; a very long line can
        if (start == null) start = any;
        if (start == null) return graph;
        // 3. all from there
        Set<RailGraph.Node> added = new LinkedHashSet<>();
        graph.create(start);
        added.add(graph.node(start));
        open.clear();
        open.add(new Step(start, null, start));
        for (int n = 0; n < 1000 && !open.isEmpty(); n++) {
            Step s = open.poll();
            RailSpot.Found parent = s.parent;
            List<RailSpot.Found> l = IRail.walk(w, s.at, false);
            l.remove(s.before);
            if (!s.at.equals(start) && isNode(s.at, l, s.before == null)) {
                boolean fresh = graph.create(s.at);
                graph.connect(parent, s.at, s.at.curve);
                added.add(graph.node(s.at));
                parent = s.at;
                if (!fresh) continue;
            } else if (s.at.equals(start) && s.before != null) { graph.connect(parent, start, s.at.curve); continue; }
            for (RailSpot.Found e : l) open.add(new Step(parent, s.at, e));
        }
        markDirty();
        for (RailGraph.Node n : added) SignalPoint.newNode(graph, n);
        return graph;
    }
    private static boolean isNode(RailSpot.Found at, List<RailSpot.Found> next, boolean first) {
        if (next.size() - (first ? 1 : 0) != 1 || at.forced) return true;
        for (RailSpot.Found n : next) if (n.forced || at.direction != null && n.bends(at.direction)) return true;
        // long lines are cut
        boolean x = (at.x & 1) != 0, z = (at.z & 1) != 0;
        return x && !z ? at.z / 2 % 16 == 0 : at.x / 2 % 16 == 0;
    }

    @Override
    public void readFromNBT(NBTTagCompound t) {
        SignalPoint.init();
        for (NBTBase b : t.getTagList("Groups", 10)) { SignalGroup g = SignalGroup.read(this, (NBTTagCompound) b); groups.put(g.id, g); }
        for (NBTBase b : t.getTagList("Graphs", 10)) { RailGraph g = RailGraph.read(this, (NBTTagCompound) b); graphs.put(g.id, g); }
        for (RailGraph g : graphs.values()) for (SignalPoint s : g.points(SignalPoint.class)) for (int i = 0; i < 2; i++) { SignalGroup a = groups.get(s.groups[i]); if (a != null && s.groups[1 - i] != null) a.beside.add(s.groups[1 - i]); }
        saved = t.getTagList("Riders", 10);
    }
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound t) {
        NBTTagList l = new NBTTagList();
        for (SignalGroup g : groups.values()) l.appendTag(g.write());
        t.setTag("Groups", l);
        l = new NBTTagList();
        for (RailGraph g : graphs.values()) l.appendTag(g.write());
        t.setTag("Graphs", l);
        l = saved != null ? saved : new NBTTagList();
        for (Rider r : riders.values()) l.appendTag(r.writeRider());
        t.setTag("Riders", l);
        return t;
    }
}

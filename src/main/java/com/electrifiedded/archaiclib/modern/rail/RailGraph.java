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

/** Connected rails: nodes and the ways between them, with what stands beside them. */
public final class RailGraph {
    public static final class Node {
        public final RailSpot spot;
        public final Vec3d normal;
        final Map<Node, Edge> to = new LinkedHashMap<>();
        Node(RailSpot s, Vec3d n) { spot = s; normal = n; }
    }
    /** another way that crosses this one */
    static final class Crossing { UUID id; double at, otherAt; RailSpot a, b; @Nullable UUID group; }

    /** one direction of a way */
    public static final class Edge {
        public final Node from, to;
        @Nullable public final Curve curve;
        public final List<EdgePoint> points = new ArrayList<>();
        final List<Crossing> crossings = new ArrayList<>();
        /** the signal section it lies in; null = signals stand on it, NONE = that of the graph */
        @Nullable UUID group = NONE;
        Edge(Node a, Node b, @Nullable Curve c) { from = a; to = b; curve = c; }
        public boolean portal() { return from.spot.dim != to.spot.dim; }
        public double length() { return portal() ? 0 : curve != null ? curve.length() : from.spot.at().distanceTo(to.spot.at()); }
        public Vec3d at(double t) { return curve != null ? curve.at(MathHelper.clamp(t, 0, 1)) : RailMath.lerp(t, from.spot.at(), to.spot.at()); }
        public Vec3d normal(double t) { return curve != null ? curve.normal(MathHelper.clamp(t, 0, 1)) : from.normal; }
        /** the same on a piece between two lifted ends */
        public Vec3d at(RailGraph g, double t) {
            if (curve == null && (from.spot.lift != 0 || to.spot.lift != 0)) { Vec3d a = bend(from, true, 0), b = bend(to, true, 0); if (a != null && b != null) return RailMath.lerp(t, a, b); }
            return at(t);
        }
        public Vec3d normal(RailGraph g, double t) {
            if (curve == null && (from.spot.lift != 0 || to.spot.lift != 0)) { Vec3d a = bend(from, false, 0), b = bend(to, false, 0); if (a != null && b != null) return RailMath.lerp(.5, a, b); }
            return normal(t);
        }
        @Nullable private static Vec3d bend(Node n, boolean place, double t) { Vec3d r = null; for (Edge e : n.to.values()) if (e.curve != null) r = place ? e.at(t) : e.normal(t); return r; }
        public Vec3d direction(boolean start) { return at(start ? .25 : 1).subtract(at(start ? 0 : .75)).normalize(); }
        public Vec3d directionAt(double d) { double l = length(), s = .5 / l; d /= l; return at(Math.min(1, d + s)).subtract(at(Math.max(0, d - s))).normalize(); }
        public boolean leadsTo(Edge o) { return portal() || o.portal() || direction(false).dotProduct(o.direction(true)) > 7 / 8.; }
        double go(double t, double way) { boolean far = Math.abs(way) > 5; double l = length(); way /= l == 0 ? 1 : l; return !far && curve != null ? curve.go(t, way) : t + way; }
        @Nullable public <T extends EdgePoint> T next(Class<T> k, double after) { for (EdgePoint p : points) if (k.isInstance(p) && p.on(this) > after) return k.cast(p); return null; }
        @Nullable public UUID group(RailGraph g) { return group == null ? null : group.equals(NONE) ? g.id : group; }
        @Nullable
        UUID groupAt(RailGraph g, double d) {
            if (group != null) return group(g);
            SignalPoint s = next(SignalPoint.class, 0);
            if (s == null) return null;
            UUID r = s.groupOf(from);
            for (EdgePoint p : points) if (p instanceof SignalPoint) { if (p.on(this) >= d) return r; r = ((SignalPoint) p).groupOf(to); }
            return r;
        }
        void group(@Nullable RailGraph g, @Nullable UUID id) { if (g != null && !Objects.equals(id, group)) again(g); group = id; }
        /** the sections of crossing ways are looked for again */
        void again(RailGraph g) {
            for (Crossing c : crossings) if (c.group != null) { SignalGroup s = g.rails.groups.get(c.group); if (s != null) s.uncross(c.id); }
            if (!crossings.isEmpty()) g.later.add(this);
        }
        void add(RailGraph g, EdgePoint p) { if (p instanceof SignalPoint) group(g, null); double d = p.on(this); int i = 0; while (i < points.size() && points.get(i).on(this) <= d) i++; points.add(i, p); }
        void remove(RailGraph g, EdgePoint p) { points.remove(p); if (p instanceof SignalPoint) group(g, next(SignalPoint.class, 0) == null ? NONE : null); }
        /** pairs of places where two ways cross */
        List<double[]> meet(Edge o) {
            List<double[]> r = new ArrayList<>();
            double y = from.spot.at().y;
            if (portal() || o.portal() || y != to.spot.at().y || y != o.from.spot.at().y || y != o.to.spot.at().y) return r;
            if (curve != null && o.curve != null && !curve.bounds().intersects(o.curve.bounds())) return r;
            int n = curve == null ? 1 : curve.segments(), m = o.curve == null ? 1 : o.curve.segments();
            for (int i = 0; i < n; i++) for (int j = 0; j < m; j++) {
                double[] c = RailMath.cross(at(i / (double) n), at((i + 1) / (double) n), o.at(j / (double) m), o.at((j + 1) / (double) m));
                if (c != null) r.add(new double[]{c[0] + i * length() / n, c[1] + j * o.length() / m});
            }
            return r;
        }
        void cross(RailGraph g, UUID id, double at, Edge o, double otherAt) {
            for (Crossing c : crossings) if (Math.abs(c.at - at) < 1 / 32. && (c.a.equals(o.from.spot) && c.b.equals(o.to.spot) || c.b.equals(o.from.spot) && c.a.equals(o.to.spot))) return;
            Crossing c = new Crossing();
            c.id = id; c.at = at; c.otherAt = otherAt; c.a = o.from.spot; c.b = o.to.spot;
            crossings.add(c);
            g.later.add(this);
        }
    }
    static final UUID NONE = new UUID(0, 0);

    public UUID id;
    final Railways rails;
    final Map<RailSpot, Node> nodes = new LinkedHashMap<>();
    public final Map<UUID, EdgePoint> points = new LinkedHashMap<>();
    private final Set<Edge> later = new LinkedHashSet<>();
    RailGraph(Railways r, UUID id) { rails = r; this.id = id; }

    public Collection<Node> nodes() { return nodes.values(); }
    public boolean isEmpty() { return nodes.isEmpty(); }
    @Nullable public Node node(@Nullable RailSpot s) { return s == null ? null : nodes.get(s); }
    public Map<Node, Edge> from(@Nullable Node n) { return n == null ? Collections.emptyMap() : n.to; }
    @Nullable public Edge edge(@Nullable Node a, @Nullable Node b) { return a == null || b == null ? null : a.to.get(b); }
    @Nullable public Edge edge(RailSpot[] s) { return edge(node(s[0]), node(s[1])); }
    @Nullable public <T extends EdgePoint> T point(Class<T> k, @Nullable UUID id) { EdgePoint p = id == null ? null : points.get(id); return k.isInstance(p) ? k.cast(p) : null; }
    public <T extends EdgePoint> List<T> points(Class<T> k) { List<T> r = new ArrayList<>(); for (EdgePoint p : points.values()) if (k.isInstance(p)) r.add(k.cast(p)); return r; }

    public void add(EdgePoint p) {
        points.put(p.id, p);
        for (int i = 0; i < 2; i++) { Edge e = edge(node(p.edge[i]), node(p.edge[1 - i])); if (e != null) e.add(this, p); }
        rails.markDirty();
    }
    @Nullable
    public EdgePoint remove(UUID id) {
        EdgePoint p = points.remove(id);
        if (p == null) return null;
        p.removed(this);
        for (int i = 0; i < 2; i++) { Edge e = edge(node(p.edge[i]), node(p.edge[1 - i])); if (e != null) e.remove(this, p); }
        rails.markDirty();
        return p;
    }
    boolean create(RailSpot.Found s) {
        // a node keeps no link to the block it was found by
        if (nodes.containsKey(s)) return false;
        RailSpot k = new RailSpot(new Vec3d(s.x / 2., s.y / 2., s.z / 2.), s.dim, s.lift);
        nodes.put(k, new Node(k, s.normal));
        return true;
    }
    void remove(RailSpot s) {
        Node n = nodes.remove(s);
        if (n == null) return;
        for (Rider r : new ArrayList<>(rails.riders.values())) if (r.graph() == this && r.isOn(n)) r.lose();
        for (Map.Entry<Node, Edge> e : n.to.entrySet()) {
            for (EdgePoint p : new ArrayList<>(e.getValue().points)) { p.lost(); points.remove(p.id); }
            for (Crossing c : e.getValue().crossings) { RailGraph g = rails.graph(c.a); if (g != null) for (int i = 0; i < 2; i++) { Edge o = g.edge(g.node(i == 0 ? c.a : c.b), g.node(i == 0 ? c.b : c.a)); if (o != null) { o.again(g); o.crossings.removeIf(q -> q.id.equals(c.id)); } } }
            Edge back = e.getKey().to.remove(n);
            if (back != null) for (EdgePoint p : new ArrayList<>(back.points)) if (points.remove(p.id) != null) p.lost();
        }
    }
    void connect(RailSpot a, RailSpot b, @Nullable Curve c) {
        Node x = nodes.get(a), y = nodes.get(b);
        if (x == null || y == null || x == y) return;
        Edge e = new Edge(x, y, c), f = new Edge(y, x, c == null ? null : c.other());
        Edge old = x.to.get(y);
        if (old != null && !old.points.isEmpty()) return;
        if (!e.portal()) {
            AxisAlignedBB box = RailMath.box(x.spot.at(), y.spot.at()).grow(c == null ? 1 : c.bounds().getAverageEdgeLength());
            if (c != null) box = c.bounds();
            for (RailGraph g : rails.graphs.values()) for (Node n : g.nodes.values()) {
                if (n.spot.dim != x.spot.dim) continue;
                for (Edge o : n.to.values()) {
                    // straight rails cross in a block that is a node already
                    if (c == null && o.curve == null || o.portal() || o.curve != null && o.curve.primary) continue;
                    if (o.from == x || o.to == x || o.from == y || o.to == y) continue;
                    if (!box.intersects(o.curve != null ? o.curve.bounds() : RailMath.box(o.from.spot.at(), o.to.spot.at()).grow(1))) continue;
                    for (double[] m : e.meet(o)) {
                        UUID id = UUID.randomUUID();
                        e.cross(this, id, m[0], o, m[1]);
                        f.cross(this, id, e.length() - m[0], o, m[1]);
                        o.cross(g, id, m[1], e, m[0]);
                        Edge back = o.to.to.get(o.from);
                        if (back != null) back.cross(g, id, o.length() - m[1], e, m[0]);
                    }
                }
            }
        }
        x.to.put(y, e);
        y.to.put(x, f);
        rails.markDirty();
    }
    /** its nodes go to another graph */
    void moveTo(RailGraph o) {
        for (Node n : new ArrayList<>(nodes.values())) o.nodes.putIfAbsent(n.spot, n);
        o.points.putAll(points);
        o.later.addAll(later);
        nodes.clear();
        points.clear();
        for (Rider r : rails.riders.values()) if (r.graph() == this) r.graph(o);
    }
    /** parts that are no longer connected become graphs */
    List<RailGraph> split() {
        List<RailGraph> r = new ArrayList<>();
        Set<Node> open = new LinkedHashSet<>(nodes.values());
        boolean first = true;
        while (!open.isEmpty()) {
            List<Node> part = new ArrayList<>();
            part.add(open.iterator().next());
            open.remove(part.get(0));
            for (int i = 0; i < part.size(); i++) for (Node n : part.get(i).to.keySet()) if (open.remove(n)) part.add(n);
            if (first) { first = false; continue; }
            RailGraph g = new RailGraph(rails, UUID.randomUUID());
            for (Node n : part) {
                nodes.remove(n.spot);
                g.nodes.put(n.spot, n);
                for (Edge e : n.to.values()) for (EdgePoint p : e.points) { points.remove(p.id); g.points.put(p.id, p); }
                for (Rider t : rails.riders.values()) if (t.graph() == this && t.isOn(n)) t.graph(g);
            }
            r.add(g);
        }
        return r;
    }
    void resolve() {
        for (Edge e : new ArrayList<>(later)) {
            if (edge(e.from, e.to) != e) continue;
            for (Crossing c : e.crossings) {
                RailGraph g = rails.graph(c.a);
                Edge o = g == null ? null : g.edge(g.node(c.a), g.node(c.b));
                if (o == null) continue;
                UUID a = e.groupAt(this, c.at), b = o.groupAt(g, c.otherAt);
                SignalGroup x = rails.groups.get(a), y = rails.groups.get(b);
                if (x == null || y == null) continue;
                c.group = a;
                x.cross(c.id, b);
                y.cross(c.id, a);
            }
        }
        later.clear();
    }

    NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setUniqueId("Id", id);
        Map<Node, Integer> index = new IdentityHashMap<>();
        for (Node n : nodes.values()) index.put(n, index.size());
        NBTTagList pl = new NBTTagList(), nl = new NBTTagList();
        for (EdgePoint p : points.values()) { NBTTagCompound q = new NBTTagCompound(); q.setString("Kind", p.kind()); p.write(q); pl.appendTag(q); }
        for (Node n : nodes.values()) {
            NBTTagCompound q = n.spot.write();
            q.setTag("Normal", RailMath.write(n.normal));
            NBTTagList el = new NBTTagList();
            for (Map.Entry<Node, Edge> e : n.to.entrySet()) {
                Integer i = index.get(e.getKey());
                if (i == null) continue;
                Edge d = e.getValue();
                NBTTagCompound k = new NBTTagCompound();
                k.setInteger("To", i);
                if (d.curve != null) k.setTag("Curve", d.curve.write(BlockPos.ORIGIN));
                if (d.group != null) k.setUniqueId("Group", d.group);
                NBTTagList l = new NBTTagList();
                for (EdgePoint p : d.points) l.appendTag(new NBTTagString(p.id.toString()));
                if (!l.isEmpty()) k.setTag("Points", l);
                l = new NBTTagList();
                for (Crossing c : d.crossings) { NBTTagCompound o = new NBTTagCompound(); o.setUniqueId("Id", c.id); o.setDouble("At", c.at); o.setDouble("Other", c.otherAt); o.setTag("A", c.a.write()); o.setTag("B", c.b.write()); if (c.group != null) o.setUniqueId("Group", c.group); l.appendTag(o); }
                if (!l.isEmpty()) k.setTag("Crossings", l);
                el.appendTag(k);
            }
            q.setTag("Edges", el);
            nl.appendTag(q);
        }
        t.setTag("Points", pl);
        t.setTag("Nodes", nl);
        return t;
    }
    static RailGraph read(Railways r, NBTTagCompound t) {
        RailGraph g = new RailGraph(r, t.getUniqueId("Id"));
        for (NBTBase b : t.getTagList("Points", 10)) { NBTTagCompound q = (NBTTagCompound) b; EdgePoint p = EdgePoint.create(q.getString("Kind")); if (p == null) continue; p.rails = r; p.read(q); g.points.put(p.id, p); }
        List<Node> l = new ArrayList<>();
        NBTTagList nl = t.getTagList("Nodes", 10);
        for (NBTBase b : nl) { NBTTagCompound q = (NBTTagCompound) b; Node n = new Node(RailSpot.read(q), RailMath.read(q.getTagList("Normal", 6))); l.add(n); g.nodes.put(n.spot, n); }
        for (int i = 0; i < l.size(); i++) for (NBTBase b : nl.getCompoundTagAt(i).getTagList("Edges", 10)) {
            NBTTagCompound k = (NBTTagCompound) b;
            Node to = l.get(k.getInteger("To"));
            Edge e = new Edge(l.get(i), to, k.hasKey("Curve") ? Curve.read(k.getCompoundTag("Curve"), BlockPos.ORIGIN) : null);
            e.group = k.hasUniqueId("Group") ? k.getUniqueId("Group") : null;
            for (NBTBase o : k.getTagList("Points", 8)) { EdgePoint p = g.points.get(UUID.fromString(((NBTTagString) o).getString())); if (p != null) e.points.add(p); }
            for (NBTBase o : k.getTagList("Crossings", 10)) { NBTTagCompound q = (NBTTagCompound) o; Crossing c = new Crossing(); c.id = q.getUniqueId("Id"); c.at = q.getDouble("At"); c.otherAt = q.getDouble("Other"); c.a = RailSpot.read(q.getCompoundTag("A")); c.b = RailSpot.read(q.getCompoundTag("B")); c.group = q.hasUniqueId("Group") ? q.getUniqueId("Group") : null; e.crossings.add(c); }
            l.get(i).to.put(to, e);
        }
        return g;
    }
}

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

/** A point that moves along the ways of a graph: a wheel. */
public final class RailPoint {
    @Nullable public RailGraph.Node a, b;
    @Nullable public RailGraph.Edge edge;
    /** from node a */
    public double position;
    /** the rails ended */
    public boolean blocked;
    public boolean upsideDown;

    /** which way to take where there are several */
    public interface Choice { Map.Entry<RailGraph.Node, RailGraph.Edge> choose(RailGraph g, boolean forward, List<Map.Entry<RailGraph.Node, RailGraph.Edge>> of); }
    /** met a point after a way, moving from node a to node b of these two; true = stop there */
    public interface Meets { boolean met(double after, EdgePoint p, RailGraph.Node from, RailGraph.Node to); }
    public interface Bends { void bend(double after, RailGraph.Edge e); }
    /** true = not through this portal */
    public interface Portals { boolean stop(RailSpot a, RailSpot b); }

    /** each piece of the way that is travelled, from and to on its rail */
    public interface Pieces { void piece(RailGraph.Edge e, double from, double to); }
    @Nullable public Pieces pieces;

    public RailPoint() {}
    public RailPoint(RailGraph.Node a, RailGraph.Node b, RailGraph.Edge e, double p) { this.a = a; this.b = b; edge = e; position = p; }
    public void set(RailPoint o) { a = o.a; b = o.b; edge = o.edge; position = o.position; }

    /** to where another one is */
    public static Choice follow(RailPoint o) {
        return (g, forward, of) -> {
            RailGraph.Node to = forward ? o.a : o.b, or = forward ? o.b : o.a;
            for (Map.Entry<RailGraph.Node, RailGraph.Edge> e : of) if (e.getKey() == to || e.getKey() == or) return e;
            List<Deque<Map.Entry<RailGraph.Node, RailGraph.Edge>>> open = new ArrayList<>();
            List<Set<RailGraph.Edge>> seen = new ArrayList<>();
            for (Map.Entry<RailGraph.Node, RailGraph.Edge> e : of) { open.add(new ArrayDeque<>(Collections.singleton(e))); seen.add(new HashSet<>(Collections.singleton(e.getValue()))); }
            for (int i = 0; i < 20; i++) for (int j = 0; j < of.size(); j++) {
                Map.Entry<RailGraph.Node, RailGraph.Edge> e = open.get(j).poll();
                if (e == null) continue;
                for (Map.Entry<RailGraph.Node, RailGraph.Edge> n : g.from(e.getKey()).entrySet()) {
                    if (!seen.get(j).add(n.getValue()) || !e.getValue().leadsTo(n.getValue())) continue;
                    if (n.getKey() == to) return of.get(j);
                    open.get(j).add(n);
                }
            }
            return of.get(0);
        };
    }
    /** -1 left, 0 straight on, 1 right */
    public Choice steer(int side) {
        return (g, forward, of) -> {
            Map.Entry<RailGraph.Node, RailGraph.Edge> best = of.get(0);
            double d = 1e9;
            for (Map.Entry<RailGraph.Node, RailGraph.Edge> e : of) {
                Vec3d now = forward ? edge.direction(false) : edge.direction(true).scale(-1);
                double q = Math.abs(side - now.crossProduct(RailMath.UP).dotProduct(e.getValue().direction(true)));
                if (q <= d) { d = q; best = e; }
            }
            return best;
        };
    }

    /** returns how far it came */
    public double travel(RailGraph g, double way, Choice c, @Nullable Meets m, @Nullable Bends t, @Nullable Portals o) {
        blocked = false;
        if (edge == null || RailMath.same(way, 0)) return 0;
        double l = edge.length(), was = position, done = way;
        position = edge.go(l == 0 ? 0 : position / l, way) * l;
        boolean on = way > 0;
        double sum = on ? -was : -l + was;
        Double stop = along(on, m, t, was, sum);
        if (stop != null) { position = stop; return position - was; }
        while (on ? position > l : position < 0) {
            List<Map.Entry<RailGraph.Node, RailGraph.Edge>> of = new ArrayList<>();
            for (Map.Entry<RailGraph.Node, RailGraph.Edge> e : g.from(on ? b : a).entrySet()) {
                if (e.getKey() == (on ? a : b)) continue;
                RailGraph.Edge back = on ? null : g.edge(e.getKey(), a);
                if (on ? edge.leadsTo(e.getValue()) : back != null && back.leadsTo(edge)) of.add(e);
            }
            Map.Entry<RailGraph.Node, RailGraph.Edge> e = of.isEmpty() ? null : of.size() == 1 ? of.get(0) : c.choose(g, on, of);
            if (e == null || o != null && e.getValue().portal() && o.stop(on ? b.spot : e.getKey().spot, on ? e.getKey().spot : a.spot)) {
                done -= on ? position - l : position;
                position = on ? l : 0;
                blocked = true;
                return done;
            }
            sum += l;
            if (on) { a = b; b = e.getKey(); edge = e.getValue(); position -= l; l = edge.length(); }
            else { b = a; a = e.getKey(); edge = g.edge(a, b); l = edge.length(); position += l; }
            stop = along(on, m, t, on ? 0 : l, sum);
            if (stop != null) { done -= position; position = stop; return done + position; }
        }
        return done;
    }
    @Nullable
    private Double along(boolean on, @Nullable Meets m, @Nullable Bends t, double was, double sum) {
        if (t != null && edge.curve != null) t.bend(Math.max(0, sum), edge);
        if (pieces != null) pieces.piece(edge, on ? was : position, on ? position : was);
        if (m == null) return null;
        double from = on ? was : position, to = on ? position : was, l = edge.length();
        for (int i = 0, n = edge.points.size(); i < n && i < edge.points.size(); i++) {
            EdgePoint p = edge.points.get(on ? i : n - i - 1);
            double d = p.on(edge);
            if (on ? d < from || d >= to : d <= from || d > to) continue;
            if (m.met(sum + (on ? d : l - d), p, on ? a : b, on ? b : a)) return d;
        }
        return null;
    }
    public Vec3d at(RailGraph g) { return at(g, false); }
    public Vec3d at(RailGraph g, boolean flip) { double l = edge.length(), t = l == 0 ? 0 : position / l; return edge.at(g, t).add(edge.normal(g, t).scale(upsideDown ^ flip ? -1 : 1)); }

    public NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        if (a != null && b != null) { t.setTag("A", a.spot.write()); t.setTag("B", b.spot.write()); }
        t.setDouble("Position", position);
        t.setBoolean("UpsideDown", upsideDown);
        return t;
    }
    public static RailPoint read(NBTTagCompound t, @Nullable RailGraph g) {
        RailPoint p = new RailPoint();
        p.upsideDown = t.getBoolean("UpsideDown");
        if (g == null || !t.hasKey("A")) return p;
        RailGraph.Node a = g.node(RailSpot.read(t.getCompoundTag("A"))), b = g.node(RailSpot.read(t.getCompoundTag("B")));
        RailGraph.Edge e = g.edge(a, b);
        if (e == null) return p;
        p.a = a; p.b = b; p.edge = e; p.position = t.getDouble("Position");
        return p;
    }

    /** where a point was when its rails went away */
    public static final class Lost {
        public final Vec3d at, direction;
        public final RailSpot spot;
        public Lost(RailPoint p) { double l = p.edge == null ? 0 : p.edge.length(), t = l == 0 ? 0 : p.position / l; direction = p.edge == null ? Vec3d.ZERO : p.b.spot.at().subtract(p.a.spot.at()); at = p.edge == null ? Vec3d.ZERO : p.edge.at(t); spot = p.a == null ? new RailSpot(Vec3d.ZERO, 0) : p.a.spot; }
        public Lost(NBTTagCompound t) { at = RailMath.read(t.getTagList("At", 6)); direction = RailMath.read(t.getTagList("Dir", 6)); spot = RailSpot.read(t); }
        public NBTTagCompound write() { NBTTagCompound t = spot.write(); t.setTag("At", RailMath.write(at)); t.setTag("Dir", RailMath.write(direction)); return t; }
        /** the way of a graph that leads through the same place in the same direction */
        @Nullable
        public RailPoint find(RailGraph g) {
            Vec3d d = direction.normalize();
            for (RailGraph.Node n : g.nodes()) {
                if (n.spot.dim != spot.dim || n.spot.at().squareDistanceTo(at) > 64 * 64) continue;
                for (Map.Entry<RailGraph.Node, RailGraph.Edge> x : g.from(n).entrySet()) {
                    RailGraph.Edge e = x.getValue();
                    if (e.portal()) continue;
                    if (e.curve == null) {
                        Vec3d p = n.spot.at(), v = x.getKey().spot.at().subtract(p), u = v.normalize();
                        double q = at.subtract(p).dotProduct(u);
                        if (u.dotProduct(d) < 7 / 8. || q < -1 / 8. || q > v.length() + 1 / 8. || p.add(u.scale(q)).squareDistanceTo(at) > 1 / 16.) continue;
                        return new RailPoint(n, x.getKey(), e, MathHelper.clamp(q, 0, v.length()));
                    }
                    if (!e.curve.bounds().contains(at) || v(e).dotProduct(d) < 7 / 8.) continue;
                    double best = 1 / 4., l = e.length(), on = -1;
                    for (double q = 0; q <= l; q += 1 / 8.) { double k = e.at(q / l).squareDistanceTo(at); if (k < best) { best = k; on = q; } }
                    if (on >= 0) return new RailPoint(n, x.getKey(), e, on);
                }
            }
            return null;
        }
        private static Vec3d v(RailGraph.Edge e) { return e.to.spot.at().subtract(e.from.spot.at()).normalize(); }
    }
}

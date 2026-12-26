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

/** The place on rails that a tile has to do with. */
public final class RailTarget {
    public interface Holder { RailTarget railTarget(); }
    /** a place found on a graph */
    public static final class Place { public final RailGraph graph; public final RailSpot[] edge; public final double at; Place(RailGraph g, RailSpot a, RailSpot b, double d) { graph = g; edge = new RailSpot[]{a, b}; at = d; } }

    private final TileEntity tile;
    private final Class<? extends EdgePoint> kind;
    private final Supplier<? extends EdgePoint> create;
    /** relative to the tile */
    public BlockPos rail = BlockPos.ORIGIN;
    /** on this bend of the rail, relative to the tile, at this segment */
    @Nullable public BlockPos curve;
    public int segment;
    public boolean front;
    /** along x or z */
    public boolean straight;
    private UUID id = UUID.randomUUID();
    @Nullable private EdgePoint point;
    @Nullable private NBTTagCompound kept;
    @Nullable private Vec3d direction, turned;

    public <T extends EdgePoint> RailTarget(TileEntity t, Class<T> k, Supplier<T> s) { tile = t; kind = k; create = s; }
    private World w() { return tile.getWorld(); }
    public BlockPos railPos() { return tile.getPos().add(rail); }
    public boolean valid() { return w().isBlockLoaded(railPos()) && IRail.at(w(), railPos()) != null; }
    @Nullable public RailShape shape() { IRail r = IRail.at(w(), railPos()); return r == null ? null : r.railShape(w(), railPos(), w().getBlockState(railPos())); }
    @Nullable public Curve curve() { IRail r = curve == null ? null : IRail.at(w(), railPos()); if (r != null) for (Curve c : r.railCurves(w(), railPos())) if (c.target().equals(tile.getPos().add(curve))) return c; return null; }
    @Nullable public EdgePoint point() { return point; }
    @Nullable public RailGraph graph() { Railways r = Railways.of(w()); if (r != null && point != null) for (RailGraph g : r.graphs.values()) if (g.points.get(id) == point) return g; return null; }
    void lose(NBTTagCompound t) { kept = t; point = null; }
    public void tick() { if (point == null) point = find(); }
    /** the tile is broken */
    public void gone() { if (point != null) { point.tileGone(tile.getPos(), front); point = null; } }

    @Nullable
    private EdgePoint find() {
        Railways r = Railways.of(w());
        if (r == null) return null;
        if (kept == null) for (RailGraph g : r.graphs.values()) { EdgePoint p = g.points.get(id); if (kind.isInstance(p)) return p; }
        if (!valid()) return null;
        Place l = place(w(), railPos(), front, curve == null ? null : tile.getPos().add(curve), segment);
        RailGraph.Edge e = l == null ? null : l.graph.edge(l.edge);
        if (e == null) return null;
        direction = e.directionAt(l.at).scale(front ? -1 : 1);
        if (turned != null) { boolean back = direction.dotProduct(turned) < -.85; turned = null; if (back) { front ^= true; return null; } }
        Vec3d d = e.direction(true);
        straight = curve == null && (Math.abs(d.x) > 1e-4 ? 1 : 0) + (Math.abs(d.y) > 1e-4 ? 1 : 0) + (Math.abs(d.z) > 1e-4 ? 1 : 0) <= 1;
        for (EdgePoint o : e.points) {
            if (Math.abs(o.on(e) - l.at) > 1e-3) continue;
            if (o.getClass() != kind) { if (!o.besides(kind, front)) return null; continue; }
            if (!o.shared()) return null;
            o.tileAdded(tile, front);
            id = o.id;
            kept = null;
            r.markDirty();
            tile.markDirty();
            return o;
        }
        EdgePoint p = create.get();
        p.rails = r;
        if (kept != null) p.readKept(kept);
        kept = null;
        p.id = id;
        boolean as = front || p instanceof EdgePoint.Single;
        p.edge = as ? l.edge : new RailSpot[]{l.edge[1], l.edge[0]};
        p.position = as ? l.at : e.length() - l.at;
        p.tileAdded(tile, front);
        l.graph.add(p);
        tile.markDirty();
        return p;
    }

    /** the way through a rail block, or at a segment of its bend, seen against (front) or along its axis */
    @Nullable
    public static Place place(World w, BlockPos p, boolean front, @Nullable BlockPos curve, int segment) {
        Railways r = Railways.of(w);
        IRail b = IRail.at(w, p);
        if (r == null || b == null) return null;
        int dim = w.provider.getDimension();
        if (curve != null) {
            for (Curve c : b.railCurves(w, p)) {
                if (!c.target().equals(curve)) continue;
                RailSpot x = new RailSpot(c.starts[0], dim, c.lift[0]), y = new RailSpot(c.starts[1], dim, c.lift[1]);
                RailGraph g = r.graph(x);
                RailGraph.Edge e = g == null ? null : g.edge(front ? new RailSpot[]{y, x} : new RailSpot[]{x, y});
                if (e == null) return null;
                double at = MathHelper.clamp((segment + 1) / 2., 0, c.length());
                return front ? new Place(g, y, x, c.length() - at) : new Place(g, x, y, at);
            }
            return null;
        }
        RailShape s = b.railShape(w, p, w.getBlockState(p));
        if (s.junction()) return null;
        // to both sides until a node comes
        Vec3d axis = s.axes.get(0).scale(front ? -1 : 1);
        List<RailSpot.Found> ends = IRail.ends(w, p, true, null);
        if (ends.size() != 2) return null;
        Vec3d m = IRail.middle(p, s);
        RailSpot.Found on = ends.get(0).at().subtract(m).dotProduct(axis) > 0 ? ends.get(0) : ends.get(1), back = on == ends.get(0) ? ends.get(1) : ends.get(0);
        double[] far = new double[2];
        RailSpot[] node = new RailSpot[2];
        RailGraph g = null;
        for (int i = 0; i < 2; i++) {
            RailSpot.Found at = i == 0 ? back : on, was = i == 0 ? on : back;
            far[i] = at.at().distanceTo(m);
            for (int n = 0; n < 64; n++) {
                RailGraph h = r.graph(at);
                if (h != null) { g = h; node[i] = at; break; }
                List<RailSpot.Found> l = IRail.walk(w, at, true);
                l.remove(was);
                if (l.size() != 1) return null;
                was = at;
                at = l.get(0);
                far[i] += at.at().distanceTo(was.at());
            }
            if (node[i] == null) return null;
        }
        RailGraph.Edge e = g.edge(new RailSpot[]{node[0] = strip(node[0]), node[1] = strip(node[1])});
        return e == null ? null : new Place(g, node[0], node[1], MathHelper.clamp(far[0], 0, e.length()));
    }
    private static RailSpot strip(RailSpot s) { return RailSpot.read(s.write()); }

    /** null = something can stand there; else why not */
    @Nullable
    public static String problem(World w, BlockPos p, boolean front, @Nullable BlockPos curve, int segment, Class<? extends EdgePoint> kind) {
        IRail b = IRail.at(w, p);
        if (b == null) return "invalid";
        if (curve == null && b.railShape(w, p, w.getBlockState(p)).junction()) return "no_junctions";
        Place l = place(w, p, front, curve, segment);
        RailGraph.Edge e = l == null ? null : l.graph.edge(l.edge);
        if (e == null) return "invalid";
        for (EdgePoint o : e.points) { double d = Math.abs(o.on(e) - l.at); if (d <= .75 && !(o.besides(kind, front) && d < .25)) return "occupied"; }
        return null;
    }

    /** a schematic was placed turned: the way it looked before, now */
    public void transform(Function<BlockPos, BlockPos> f, Function<Vec3d, Vec3d> dir) { id = UUID.randomUUID(); rail = f.apply(rail); if (curve != null) curve = f.apply(curve); if (direction != null) turned = dir.apply(direction); }

    /** saved data seen in a mirror: which side is the front shows when the rail is there */
    public static void mirror(NBTTagCompound t, Mirror m) {
        for (String k : new String[]{"Rail", "RailCurve"}) if (t.hasKey(k)) t.setLong(k, com.electrifiedded.archaiclib.modern.build.Schematic.turn(BlockPos.fromLong(t.getLong(k)), m, Rotation.NONE).toLong());
        if (!t.hasKey("RailDir")) return;
        Vec3d v = RailMath.read(t.getTagList("RailDir", 6));
        t.setTag("RailDir", RailMath.write(new Vec3d(m == Mirror.FRONT_BACK ? -v.x : v.x, v.y, m == Mirror.LEFT_RIGHT ? -v.z : v.z)));
        t.setBoolean("RailMirrored", !t.getBoolean("RailMirrored"));
    }

    public void write(NBTTagCompound t) {
        t.setUniqueId("RailId", id);
        t.setLong("Rail", rail.toLong());
        if (curve != null) { t.setLong("RailCurve", curve.toLong()); t.setInteger("RailSegment", segment); }
        t.setBoolean("RailFront", front);
        t.setBoolean("RailStraight", straight);
        if (kept != null) t.setTag("RailKept", kept);
        if (direction != null) t.setTag("RailDir", RailMath.write(direction));
    }
    public void read(NBTTagCompound t) {
        if (t.hasUniqueId("RailId")) id = t.getUniqueId("RailId");
        rail = BlockPos.fromLong(t.getLong("Rail"));
        curve = t.hasKey("RailCurve") ? BlockPos.fromLong(t.getLong("RailCurve")) : null;
        segment = t.getInteger("RailSegment");
        front = t.getBoolean("RailFront");
        straight = t.getBoolean("RailStraight");
        kept = t.hasKey("RailKept") ? t.getCompoundTag("RailKept") : null;
        direction = t.hasKey("RailDir") ? RailMath.read(t.getTagList("RailDir", 6)) : null;
        if (t.getBoolean("RailMirrored")) { id = UUID.randomUUID(); turned = direction; }
    }
}

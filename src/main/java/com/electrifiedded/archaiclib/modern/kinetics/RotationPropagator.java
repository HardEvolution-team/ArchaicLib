/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Spreads rotation from part to part. Works through a queue, so long shaft lines do not grow the call stack, and only
 * looks at loaded chunks.
 */
public final class RotationPropagator {
    private RotationPropagator() {}

    private static final int MAX_FLICKER = 128;

    // ---- ratios ----

    /** speed of {@code to} for each rpm of {@code from}; 0 = not connected */
    public static float ratio(TileKinetic from, TileKinetic to) {
        IBlockState sf = from.rotorState(), st = to.rotorState();
        if (!(sf.getBlock() instanceof IRotor) || !(st.getBlock() instanceof IRotor)) return 0;
        IRotor rf = (IRotor) sf.getBlock(), rt = (IRotor) st.getBlock();
        BlockPos d = to.getPos().subtract(from.getPos());
        EnumFacing dir = EnumFacing.getFacingFromVector(d.getX(), d.getY(), d.getZ());
        int dist = Math.abs(d.getX()) + Math.abs(d.getY()) + Math.abs(d.getZ());
        boolean straight = Math.abs(IRotor.along(dir.getAxis(), d)) == dist;
        boolean shafts = straight && rf.shaftTowards(from.getWorld(), from.getPos(), sf, dir)
                && rt.shaftTowards(to.getWorld(), to.getPos(), st, dir.getOpposite());

        float custom = from.customRatio(to, d, shafts);
        if (custom != 0) return custom;

        if (shafts) {
            float in = endFactor(to, dir.getOpposite());
            return in == 0 ? 0 : endFactor(from, dir) / in;
        }

        IRotor.Cog cf = rf.cog(sf), ct = rt.cog(st);
        if (cf == IRotor.Cog.NONE || ct == IRotor.Cog.NONE) return 0;
        Axis af = rf.rotorAxis(sf), at = rt.rotorAxis(st);
        if (cf == IRotor.Cog.LARGE && ct == IRotor.Cog.LARGE) return bevel(af, at, d);
        if (cf != ct) return af == at && diagonal(af, d) ? (cf == IRotor.Cog.LARGE ? -2f : -.5f) : 0;
        return dist == 1 && af == at && dir.getAxis() != af ? -1 : 0;
    }

    /** two large cogwheels at a right angle */
    private static float bevel(Axis a, Axis b, BlockPos d) {
        if (a == b) return 0;
        for (Axis x : Axis.values()) if ((IRotor.along(x, d) != 0) != (x == a || x == b)) return 0;
        return IRotor.along(a, d) > 0 ^ IRotor.along(b, d) > 0 ? -1 : 1;
    }

    private static boolean diagonal(Axis axis, BlockPos d) {
        for (Axis x : Axis.values()) if (Math.abs(IRotor.along(x, d)) != (x == axis ? 0 : 1)) return false;
        return true;
    }

    private static float endFactor(TileKinetic t, EnumFacing side) {
        return t instanceof ISplitShaft && (t.hasSource() || t.isGenerator()) ? ((ISplitShaft) t).shaftFactor(side) : 1;
    }

    private static float conveyed(TileKinetic from, TileKinetic to) {
        float c = from.speedTo(to);
        if (Float.isNaN(c)) c = to.speedFrom(from);
        return Float.isNaN(c) ? from.theoreticalSpeed() * ratio(from, to) : c;
    }

    public static boolean connected(TileKinetic a, TileKinetic b) { return ratio(a, b) != 0 || a.customConnection(b) || !Float.isNaN(a.speedTo(b)) || !Float.isNaN(b.speedFrom(a)); }

    // ---- neighbours ----

    @Nullable
    static TileKinetic at(World w, BlockPos pos) {
        if (!w.isBlockLoaded(pos)) return null;
        TileEntity t = w.getTileEntity(pos);
        return t instanceof TileKinetic && !t.isInvalid() ? (TileKinetic) t : null;
    }

    private static List<BlockPos> places(TileKinetic t) {
        List<BlockPos> l = new ArrayList<>(18);
        for (EnumFacing f : EnumFacing.VALUES) l.add(t.getPos().offset(f));
        t.addConnectionPlaces(l);
        return l;
    }

    private static List<TileKinetic> neighbours(TileKinetic t) {
        List<TileKinetic> l = new ArrayList<>();
        for (BlockPos p : places(t)) {
            TileKinetic n = at(t.getWorld(), p);
            if (n != null && (connected(t, n) || connected(n, t))) l.add(n);
        }
        return l;
    }

    // ---- spreading ----

    /** a part appeared or turns on its own now */
    public static void added(TileKinetic t) {
        if (t.getWorld().isRemote || !t.getWorld().isBlockLoaded(t.getPos())) return;
        spread(t);
    }

    private static void spread(TileKinetic start) {
        ArrayDeque<TileKinetic> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            TileKinetic t = queue.poll();
            if (!t.isInvalid()) spreadFrom(t, queue);
        }
    }

    private static void spreadFrom(TileKinetic t, Deque<TileKinetic> queue) {
        World w = t.getWorld();
        for (TileKinetic n : neighbours(t)) {
            if (n.isInvalid()) continue;
            float mine = t.theoreticalSpeed(), its = n.theoreticalSpeed();
            float out = conveyed(t, n), in = conveyed(n, t);
            if (out == 0 && in == 0) continue;

            boolean against = out != 0 && its != 0 && Math.signum(out) != Math.signum(its);
            boolean tooFast = Math.abs(out) > KineticConfig.maxRpm || Math.abs(in) > KineticConfig.maxRpm;
            if (against || tooFast || t.flicker() > MAX_FLICKER) {
                w.destroyBlock(t.getPos(), true);
                return;
            }
            // the neighbour is faster: it drives this part
            if (Math.abs(in) > Math.abs(mine)) {
                drive(n, t, in);
                queue.addFirst(t);
                return;
            }
            // this part is faster: it drives the neighbour
            if (Math.abs(out) >= Math.abs(its)) {
                if (!t.hasNetwork() || t.network.equals(n.network)) {
                    // a loop inside one network must close with the same speed
                    if (Math.abs(out) > Math.abs(its) * (1 + 1 / 65536f)) { w.destroyBlock(t.getPos(), true); return; }
                    continue;
                }
                if (t.hasSource() && t.source.equals(n.getPos())) t.removeSource();
                drive(t, n, out);
                queue.add(n);
                continue;
            }
            if (Math.abs(its - out) <= 1e-4f) continue;
            drive(t, n, out);
            queue.add(n);
        }
    }

    private static void drive(TileKinetic from, TileKinetic to, float speed) {
        float before = to.speed();
        to.setSource(from.getPos());
        to.setSpeed(speed);
        to.onSpeedChanged(before);
        to.sync();
    }

    /** a part goes away (or is cut off): everything it drove looks for another source */
    public static void removed(TileKinetic t) {
        World w = t.getWorld();
        if (w.isRemote || t.theoreticalSpeed() == 0) return;
        for (BlockPos p : places(t)) {
            TileKinetic n = at(w, p);
            if (n != null && n.hasSource() && n.source.equals(t.getPos())) lostSource(n);
        }
    }

    private static void lostSource(TileKinetic start) {
        World w = start.getWorld();
        BlockPos missing = start.source;
        List<TileKinetic> candidates = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start.getPos());
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            TileKinetic t = at(w, p);
            if (t == null) continue;
            // neighbours first: connections of split shafts depend on the source that is about to be cleared
            List<TileKinetic> around = neighbours(t);
            t.removeSource();
            t.sync();
            for (TileKinetic n : around) {
                if (n.getPos().equals(missing) || !n.hasSource()) continue;
                if (!n.source.equals(p)) { candidates.add(n); continue; }
                if (n.isGenerator()) candidates.add(n);
                queue.add(n.getPos());
            }
        }
        for (TileKinetic t : candidates) if (!t.isInvalid() && (t.hasSource() || t.isGenerator())) { spread(t); return; }
    }
}

/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import javax.annotation.Nullable;
import java.util.*;

/** Draws at its back, presses at its front, and spreads that over the pipes on both sides. */
public abstract class PumpFlow extends PipeFlow {
    private boolean frontAgain, backAgain;

    protected PumpFlow(TileEntity t) { super(t); }

    /** null if this is not the state of a pump */
    @Nullable protected abstract EnumFacing front(IBlockState s);
    protected abstract float rpm();

    @Override public boolean opens(IBlockState s, EnumFacing d) { EnumFacing f = front(s); return f != null && f.getAxis() == d.getAxis(); }

    private boolean pullsAt(EnumFacing d) { return d != front(state()); }
    void pressAgain(EnumFacing d) {
        IBlockState s = state();
        if (!opens(s, d)) return;
        if (d == front(s)) frontAgain = true; else backAgain = true;
        wipe(s);
    }

    /** server: the speed is another one */
    public void speedChanged() {
        World w = tile.getWorld();
        IBlockState s = state();
        EnumFacing f = front(s);
        if (f == null) return;
        BlockPos a = tile.getPos().offset(f), b = tile.getPos().offset(f.getOpposite());
        PipeGraph.changed(w, a, w.getBlockState(a));
        PipeGraph.changed(w, b, w.getBlockState(b));
        wipe(s);
        frontAgain = backAgain = true;
    }

    @Override
    public void tick() {
        super.tick();
        EnumFacing f = front(state());
        if (f == null) return;
        float p = Math.abs(rpm());
        for (EnumFacing d : new EnumFacing[]{f, f.getOpposite()}) {
            PipeSide s = side(d);
            if (s == null) continue;
            s.in = d == f ? 0 : p;
            s.out = d == f ? p : 0;
        }
        if (tile.getWorld().isRemote) return;
        if (backAgain) { backAgain = false; spread(f.getOpposite()); }
        if (frontAgain) { frontAgain = false; spread(f); }
    }

    /** a pipe on the way: how far, and for its sides whether the fluid comes in there */
    private static final class Node { final int distance; final Boolean[] in = new Boolean[6]; Node(int d) { distance = d; } }

    private void spread(EnumFacing side) {
        float p = Math.abs(rpm());
        if (p == 0) return;
        World w = tile.getWorld();
        BlockPos pos = tile.getPos();
        PipeFace start = new PipeFace(pos, side);
        boolean pull = pullsAt(side);
        if (!pull) PipeGraph.resetNetworks(w, pos, side.getOpposite());
        if (endsAt(w, start, pull)) return;
        Map<BlockPos, Node> graph = new HashMap<>();
        Set<PipeFace> targets = new HashSet<>();
        graph.computeIfAbsent(pos, k -> new Node(0)).in[side.getIndex()] = pull;
        graph.computeIfAbsent(start.next(), k -> new Node(1)).in[side.getOpposite().getIndex()] = !pull;
        Deque<BlockPos> frontier = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        frontier.add(start.next());
        while (!frontier.isEmpty()) {
            BlockPos at = frontier.poll();
            if (!w.isBlockLoaded(at) || !visited.add(at)) continue;
            PipeFlow f = PipeGraph.at(w, at);
            if (f == null) continue;
            IBlockState s = w.getBlockState(at);
            Node node = graph.get(at);
            for (EnumFacing d : EnumFacing.VALUES) {
                PipeFace face = new PipeFace(at, d);
                BlockPos next = face.next();
                if (!f.opens(s, d) || !w.isBlockLoaded(next) || face.equals(start.mirrored())) continue;
                if (endsAt(w, face, pull)) { node.in[d.getIndex()] = pull; targets.add(face); continue; }
                PipeFlow o = PipeGraph.at(w, next);
                if (o == null || o instanceof PumpFlow || visited.contains(next) || !o.opens(w.getBlockState(next), d.getOpposite())) continue;
                node.in[d.getIndex()] = pull;
                if (node.distance + 1 >= PipeGraph.range) { targets.add(face); continue; }
                graph.computeIfAbsent(next, k -> new Node(node.distance + 1)).in[d.getOpposite().getIndex()] = !pull;
                frontier.add(next);
            }
        }
        Map<Integer, Set<PipeFace>> good = new HashMap<>();
        search(graph, targets, good, pos, side.getOpposite(), pull);
        for (Set<PipeFace> l : good.values()) {
            int branches = Math.max(1, l.size() - 1);
            for (PipeFace f : l) {
                if (f.at().equals(pos)) continue;
                PipeFlow o = PipeGraph.at(w, f.at());
                if (o != null) o.press(f.side(), graph.get(f.at()).in[f.side().getIndex()], p / branches);
            }
        }
    }

    /** keeps only the ways that lead to an end, by distance */
    private static boolean search(Map<BlockPos, Node> graph, Set<PipeFace> targets, Map<Integer, Set<PipeFace>> good, BlockPos at, EnumFacing from, boolean pull) {
        Node n = graph.get(at);
        if (n == null) return false;
        boolean any = false;
        for (EnumFacing d : EnumFacing.VALUES) {
            Boolean in = n.in[d.getIndex()];
            if (d == from || in == null) continue;
            PipeFace f = new PipeFace(at, d);
            if (!targets.contains(f) && (in != pull || !search(graph, targets, good, f.next(), d.getOpposite(), pull))) continue;
            good.computeIfAbsent(n.distance, k -> new HashSet<>()).add(f);
            any = true;
        }
        if (any) good.computeIfAbsent(n.distance, k -> new HashSet<>()).add(new PipeFace(at, from));
        return any;
    }

    private static boolean endsAt(World w, PipeFace f, boolean pull) {
        BlockPos p = f.next();
        EnumFacing back = f.side().getOpposite();
        PipeFlow o = PipeGraph.at(w, p);
        boolean open = o != null && o.opens(w.getBlockState(p), back);
        if (open && o instanceof PumpFlow) return ((PumpFlow) o).pullsAt(back) != pull;
        return !open && (PipeGraph.handler(w, p, back) != null || PipeGraph.isOpenEnd(w, f.at(), f.side()));
    }
}

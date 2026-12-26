/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import java.util.*;

/** From one tank or open end along the streams to all places where they end; moves the fluid. */
final class PipeNetwork {
    private static final int STEPS = 16;
    private record Open(PipeFace face, PipeSide side) {}
    private static final class Target { final PipeFace face; PipeSource source; Target(PipeFace f, PipeSource s) { face = f; source = s; } }

    private final World world;
    private final PipeFace start;
    private int speed, wait;
    private final List<PipeFace> queued = new ArrayList<>();
    private final Set<Open> frontier = new LinkedHashSet<>();
    private final Set<BlockPos> visited = new HashSet<>();
    private final List<Target> targets = new ArrayList<>();
    private FluidStack fluid;

    PipeNetwork(World w, PipeFace f) { world = w; start = f; reset(); }

    void reset() {
        frontier.clear();
        visited.clear();
        targets.clear();
        queued.clear();
        fluid = null;
        queued.add(start);
        wait = 2;
    }

    private PipeSide get(PipeFace f) { PipeFlow p = PipeGraph.at(world, f.at()); return p == null ? null : p.side(f.side()); }

    void tick(PipeSource from) {
        if (wait > 0) { wait--; return; }
        for (int i = 0; i < STEPS && step(); i++);
        IFluidHandler source = from.handler(world);
        if (source == null || targets.isEmpty() || fluid == null) return;
        // what stands at the ends may have changed
        if (world.getTotalWorldTime() % 40 == 0) for (Target t : targets) {
            PipeSide s = get(t.face);
            if (s != null && s.source != null && s.source.ends()) t.source = s.source;
        }
        int n = move(source, speed, false);
        if (n > 0) move(source, n, true);
    }

    /** @return whether there are new pipes to go on with */
    private boolean step() {
        boolean more = false;
        for (Iterator<PipeFace> it = queued.iterator(); it.hasNext(); ) {
            PipeFace f = it.next();
            if (!world.isBlockLoaded(f.at())) continue;
            PipeSide s = get(f);
            if (s != null) {
                if (f.equals(start)) speed = (int) Math.max(1, s.in / 2);
                frontier.add(new Open(f, s));
            }
            it.remove();
        }
        for (Iterator<Open> it = frontier.iterator(); it.hasNext(); ) {
            Open o = it.next();
            PipeSide.Flow flow = o.side.flow;
            if (flow == null) continue;
            if (fluid != null && !flow.fluid.isFluidEqual(fluid)) { it.remove(); continue; }
            if (!flow.inbound) { if (o.side.balance() >= 0) it.remove(); continue; }
            if (!flow.complete) continue;
            if (fluid == null) fluid = flow.fluid;
            boolean done = true;
            for (EnumFacing d : EnumFacing.VALUES) {
                if (d == o.face.side()) continue;
                PipeFace f = new PipeFace(o.face.at(), d);
                PipeSide s = get(f);
                if (s == null) continue;
                if (s.flow == null) { if (s.out > 0) done = false; continue; }
                if (s.flow.inbound) { if (s.balance() > 0) done = false; continue; }
                if (!s.flow.complete || !s.findSource(world, f.at())) { done = false; continue; }
                if (s.source.ends()) { targets.add(new Target(f, s.source)); continue; }
                if (visited.add(f.next())) { queued.add(f.mirrored()); more = true; }
            }
            if (done) it.remove();
        }
        return more;
    }

    private FluidStack draw(IFluidHandler h, int n, boolean really) {
        for (IFluidTankProperties p : h.getTankProperties()) {
            FluidStack c = p.getContents();
            if (c == null || c.amount <= 0 || !c.isFluidEqual(fluid)) continue;
            c = h.drain(new FluidStack(c, n), really);
            if (c != null && c.amount > 0) return c;
            break;
        }
        FluidStack c = h.drain(n, false);
        return c == null || c.amount <= 0 || !c.isFluidEqual(fluid) ? null : really ? h.drain(n, true) : c;
    }

    /** shares out evenly; @return how much found room */
    private int move(IFluidHandler source, int n, boolean really) {
        FluidStack f = draw(source, n, really);
        if (f == null) return 0;
        int all = f.amount, left = all;
        Map<IFluidHandler, Integer> given = new IdentityHashMap<>();
        List<Target> open = new ArrayList<>(targets);
        while (!open.isEmpty() && left > 0) {
            int part = left / open.size(), more = left % open.size();
            for (Iterator<Target> it = open.iterator(); it.hasNext() && left > 0; ) {
                Target t = it.next();
                int give = part;
                if (more > 0) { give++; more--; }
                IFluidHandler h = t.source.handler(world);
                if (h == null) { it.remove(); continue; }
                int before = really ? 0 : given.getOrDefault(h, 0), want = give + before;
                int took = h.fill(new FluidStack(f, want), really);
                if (!really) given.put(h, took);
                left -= Math.max(0, took - before);
                if (took < want) it.remove();
            }
        }
        // a tank that takes less than it promised
        if (really && left > 0) source.fill(new FluidStack(f, left), true);
        return all - left;
    }
}

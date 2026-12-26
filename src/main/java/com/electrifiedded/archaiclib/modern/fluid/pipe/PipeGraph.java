/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import com.electrifiedded.archaiclib.modern.fluid.WorldFluids;
import javax.annotation.Nullable;
import java.util.*;

/**
 * Pipes that belong together. A pipe block calls {@link #schedule} from onBlockAdded and whenever its open sides change,
 * {@link #neighbour} from neighborChanged, {@link #changed} from updateTick and, before super, from breakBlock.
 */
public final class PipeGraph {
    private PipeGraph() {}
    /** pipes that a pump reaches */
    public static int range = 16;

    @Nullable
    public static PipeFlow at(IBlockAccess w, BlockPos p) {
        TileEntity t = w.getTileEntity(p);
        return t instanceof IPipeHost && !t.isInvalid() ? ((IPipeHost) t).pipeFlow() : null;
    }

    @Nullable
    public static IFluidHandler handler(IBlockAccess w, BlockPos p, EnumFacing side) {
        if (w instanceof World && !((World) w).isBlockLoaded(p)) return null;
        TileEntity t = w.getTileEntity(p);
        return t == null || t.isInvalid() ? null : t.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, side);
    }

    /** would a pipe turn to the block at {@code p}, which lies in this direction? */
    public static boolean connects(IBlockAccess w, BlockPos p, EnumFacing direction) {
        IBlockState s = w.getBlockState(p);
        if (WorldFluids.isCauldron(s)) return true;
        PipeFlow f = at(w, p);
        return f != null ? f.joins(s, direction.getOpposite()) : handler(w, p, direction.getOpposite()) != null;
    }

    static boolean isOpenEnd(World w, BlockPos pos, EnumFacing side) {
        BlockPos p = pos.offset(side);
        IBlockState s = w.getBlockState(p);
        PipeFlow f = at(w, p);
        if (f != null && f.opens(s, side.getOpposite())) return false;
        if (WorldFluids.isCauldron(s)) return true;
        return !s.isSideSolid(w, p, side.getOpposite()) && handler(w, p, side.getOpposite()) == null && s.getBlock().isReplaceable(w, p) && s.getBlockHardness(w, p) != -1;
    }

    // ---- for blocks ----

    public static void schedule(World w, BlockPos pos) { if (!w.isRemote) w.scheduleUpdate(pos, w.getBlockState(pos).getBlock(), 1); }

    public static void neighbour(World w, BlockPos pos, IBlockState s, BlockPos from) {
        if (w.isRemote || at(w, from) != null || WorldFluids.of(w.getBlockState(from)) != null) return;
        PipeFlow f = at(w, pos);
        if (f == null) return;
        for (EnumFacing d : EnumFacing.VALUES) if (pos.offset(d).equals(from) && f.opens(s, d)) schedule(w, pos);
    }

    /** takes the pressure off everything connected and lets the pumps there press again */
    public static void changed(World w, BlockPos start, IBlockState state) {
        if (w.isRemote) return;
        record Step(int distance, BlockPos at) {}
        Deque<Step> frontier = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        Map<PumpFlow, Set<EnumFacing>> pumps = new LinkedHashMap<>();
        frontier.add(new Step(0, start));
        while (!frontier.isEmpty()) {
            Step c = frontier.poll();
            if (!visited.add(c.at)) continue;
            IBlockState s = c.at.equals(start) ? state : w.getBlockState(c.at);
            PipeFlow p = at(w, c.at);
            if (p == null) continue;
            p.wipe(s);
            for (EnumFacing d : EnumFacing.VALUES) {
                BlockPos n = c.at.offset(d);
                if (!p.opens(s, d) || !w.isBlockLoaded(n)) continue;
                PipeFlow o = at(w, n);
                if (o == null || !o.opens(w.getBlockState(n), d.getOpposite())) continue;
                if (o instanceof PumpFlow) { pumps.computeIfAbsent((PumpFlow) o, k -> EnumSet.noneOf(EnumFacing.class)).add(d.getOpposite()); continue; }
                if (!visited.contains(n) && (c.distance < range || o.pressed())) frontier.add(new Step(c.distance + 1, n));
            }
        }
        pumps.forEach((p, l) -> { for (EnumFacing d : l) p.pressAgain(d); });
    }

    static void resetNetworks(World w, BlockPos start, EnumFacing side) {
        Deque<BlockPos> frontier = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        frontier.add(start);
        while (!frontier.isEmpty()) {
            BlockPos p = frontier.poll();
            PipeFlow f = visited.add(p) ? at(w, p) : null;
            if (f == null) continue;
            for (EnumFacing d : EnumFacing.VALUES) {
                if (p.equals(start) && d != side || visited.contains(p.offset(d))) continue;
                PipeSide s = f.side(d);
                if (s == null || s.flow == null || !s.flow.inbound) continue;
                s.resetNetwork();
                frontier.add(p.offset(d));
            }
        }
    }
}

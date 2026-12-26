/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import javax.annotation.Nullable;
import java.util.function.Predicate;

/** What lies beyond one side of a pipe. */
abstract class PipeSource {
    final PipeFace face;
    PipeSource(PipeFace f) { face = f; }

    /** a network of pipes ends here */
    boolean ends() { return true; }
    @Nullable IFluidHandler handler(World w) { return null; }

    /** what could flow in */
    @Nullable
    FluidStack offers(World w, Predicate<FluidStack> lets) {
        IFluidHandler h = handler(w);
        if (h == null) return null;
        FluidStack any = h.drain(1, false);
        if (any == null || lets.test(any)) return any;
        for (IFluidTankProperties p : h.getTankProperties()) {
            FluidStack c = p.getContents();
            if (c == null || c.amount <= 0 || !lets.test(c)) continue;
            c = c.copy();
            c.amount = 1;
            return h.drain(c, false);
        }
        return null;
    }

    static final class Tank extends PipeSource {
        Tank(PipeFace f) { super(f); }
        @Override IFluidHandler handler(World w) { return PipeGraph.handler(w, face.next(), face.side().getOpposite()); }
    }

    static final class Pipe extends PipeSource {
        Pipe(PipeFace f) { super(f); }
        @Override boolean ends() { return false; }
        @Override FluidStack offers(World w, Predicate<FluidStack> lets) {
            PipeFlow p = PipeGraph.at(w, face.next());
            FluidStack f = p == null ? null : p.givesOut(face.side().getOpposite());
            return f != null && lets.test(f) ? f : null;
        }
    }

    static final class Wall extends PipeSource {
        Wall(PipeFace f) { super(f); }
        @Override boolean ends() { return false; }
    }
}

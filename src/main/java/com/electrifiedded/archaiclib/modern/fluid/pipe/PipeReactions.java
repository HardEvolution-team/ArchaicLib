/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.init.Blocks;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import com.electrifiedded.archaiclib.modern.fluid.WorldFluids;
import java.util.HashMap;
import java.util.Map;

/** What becomes of two fluids that meet in or in front of a pipe. */
public final class PipeReactions {
    private PipeReactions() {}
    /** two fluids are about to meet in this pipe */
    public static java.util.function.BiConsumer<World, BlockPos> meeting = (w, p) -> {};
    /** the stone that lava makes with a fluid other than water */
    public static final Map<String, IBlockState> WITH_LAVA = new HashMap<>();

    private static IBlockState special(Fluid a, Fluid b) { return a == FluidRegistry.LAVA ? WITH_LAVA.get(b.getName()) : b == FluidRegistry.LAVA ? WITH_LAVA.get(a.getName()) : null; }

    static void inPipe(World w, BlockPos pos, FluidStack one, FluidStack two) {
        Fluid a = one.getFluid(), b = two.getFluid();
        meeting.accept(w, pos);
        w.destroyBlock(pos, true);
        IBlockState s = a == FluidRegistry.WATER && b == FluidRegistry.LAVA || a == FluidRegistry.LAVA && b == FluidRegistry.WATER ? Blocks.COBBLESTONE.getDefaultState() : special(a, b);
        if (s != null) w.setBlockState(pos, s);
    }

    static void spill(World w, BlockPos pos, Fluid pipe, IBlockState there) {
        Fluid f = WorldFluids.of(there);
        boolean source = WorldFluids.isSource(w, pos, there);
        IBlockState s = null;
        if (pipe == FluidRegistry.WATER && f == FluidRegistry.LAVA) s = (source ? Blocks.OBSIDIAN : Blocks.COBBLESTONE).getDefaultState();
        else if (pipe == FluidRegistry.LAVA && f == FluidRegistry.WATER) s = (source ? Blocks.STONE : Blocks.COBBLESTONE).getDefaultState();
        else if (f != null && (pipe == FluidRegistry.LAVA || !source)) s = special(pipe, f);
        if (s != null) w.setBlockState(pos, s);
    }
}

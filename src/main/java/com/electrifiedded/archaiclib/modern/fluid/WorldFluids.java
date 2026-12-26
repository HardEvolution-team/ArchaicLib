/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid;

import net.minecraft.block.Block;
import net.minecraft.block.BlockCauldron;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidBlock;
import javax.annotation.Nullable;

/** Liquids as blocks: vanilla ones, those of mods and full cauldrons. */
public final class WorldFluids {
    private WorldFluids() {}

    /** the fluid of a block, whether it flows or not */
    @Nullable
    public static Fluid of(IBlockState s) {
        Block b = s.getBlock();
        if (b instanceof IFluidBlock) return ((IFluidBlock) b).getFluid();
        if (b instanceof BlockLiquid) return s.getMaterial() == Material.LAVA ? FluidRegistry.LAVA : FluidRegistry.WATER;
        return null;
    }

    public static boolean isSource(World w, BlockPos p, IBlockState s) {
        Block b = s.getBlock();
        if (b instanceof IFluidBlock) return ((IFluidBlock) b).canDrain(w, p);
        return b instanceof BlockLiquid && s.getValue(BlockLiquid.LEVEL) == 0;
    }

    public static boolean isCauldron(IBlockState s) { return s.getBlock() == Blocks.CAULDRON; }

    /** the source block of a fluid; {@code flows} = it spreads at once. null = this fluid has no block */
    @Nullable
    public static IBlockState block(Fluid f, boolean flows) {
        if (f == FluidRegistry.WATER) return (flows ? Blocks.FLOWING_WATER : Blocks.WATER).getDefaultState();
        if (f == FluidRegistry.LAVA) return (flows ? Blocks.FLOWING_LAVA : Blocks.LAVA).getDefaultState();
        return f.canBePlacedInWorld() ? f.getBlock().getDefaultState() : null;
    }

    /** water that comes back by itself */
    private static boolean endless(World w, BlockPos p) {
        IBlockState below = w.getBlockState(p.down());
        if (!below.getMaterial().isSolid() && !(of(below) == FluidRegistry.WATER && isSource(w, p.down(), below))) return false;
        int n = 0;
        for (EnumFacing f : EnumFacing.HORIZONTALS) {
            IBlockState s = w.getBlockState(p.offset(f));
            if (s.getBlock() instanceof BlockLiquid && s.getMaterial() == Material.WATER && s.getValue(BlockLiquid.LEVEL) == 0) n++;
        }
        return n > 1;
    }

    /** a bucket out of a source block or a full cauldron; null if there is none */
    @Nullable
    public static FluidStack take(World w, BlockPos p, boolean really) {
        IBlockState s = w.getBlockState(p);
        if (isCauldron(s)) {
            if (s.getValue(BlockCauldron.LEVEL) < 3) return null;
            if (really) Blocks.CAULDRON.setWaterLevel(w, p, s, 0);
            return new FluidStack(FluidRegistry.WATER, 1000);
        }
        Fluid f = of(s);
        if (f == null || !isSource(w, p, s)) return null;
        if (s.getBlock() instanceof IFluidBlock) return ((IFluidBlock) s.getBlock()).drain(w, p, really);
        if (really && !(f == FluidRegistry.WATER && endless(w, p))) w.setBlockToAir(p);
        return new FluidStack(f, 1000);
    }
}

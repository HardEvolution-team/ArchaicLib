/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import com.electrifiedded.archaiclib.modern.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.*;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.function.Supplier;

/** Facing in six directions and a shaft along one of the two axes across it (gauges, deployers, pistons...). */
public class BlockKineticDual extends BlockKinetic {
    public BlockKineticDual(ModernSpec s, Supplier<? extends TileKinetic> tile) { super(s, tile, ModernProps.FACING6, ModernProps.ALONG_FIRST); }
    protected BlockKineticDual(ModernSpec s, Supplier<? extends TileKinetic> tile, net.minecraft.block.properties.IProperty<?> more) { super(s, tile, ModernProps.FACING6, ModernProps.ALONG_FIRST, more); }

    @Override
    public Axis rotorAxis(IBlockState s) {
        boolean first = s.getValue(ModernProps.ALONG_FIRST);
        switch (s.getValue(ModernProps.FACING6).getAxis()) {
            case X: return first ? Axis.Y : Axis.Z;
            case Y: return first ? Axis.X : Axis.Z;
            default: return first ? Axis.X : Axis.Y;
        }
    }

    protected EnumFacing placedFacing(BlockPos pos, EnumFacing side, EntityLivingBase p) {
        if (p == null) return side;
        EnumFacing f = EnumFacing.getDirectionFromEntityLiving(pos, p);
        return p.isSneaking() ? f.getOpposite() : f;
    }
    protected boolean placedAlong(EntityLivingBase p) { return p != null && p.getHorizontalFacing().getAxis() == Axis.X; }

    protected static boolean shaftAt(World w, BlockPos pos, EnumFacing f) {
        BlockPos n = pos.offset(f);
        IBlockState s = w.getBlockState(n);
        return s.getBlock() instanceof IRotor && ((IRotor) s.getBlock()).shaftTowards(w, n, s, f.getOpposite());
    }

    @Override
    public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase p) {
        EnumFacing f = placedFacing(pos, side, p);
        boolean along;
        if (f.getAxis().isHorizontal()) along = (shaftAt(w, pos, EnumFacing.UP) || shaftAt(w, pos, EnumFacing.DOWN)) == (f.getAxis() == Axis.X);
        else {
            along = placedAlong(p);
            boolean x = shaftAt(w, pos, EnumFacing.EAST) || shaftAt(w, pos, EnumFacing.WEST), z = shaftAt(w, pos, EnumFacing.NORTH) || shaftAt(w, pos, EnumFacing.SOUTH);
            if (x != z) along = x;
        }
        return getDefaultState().withProperty(ModernProps.FACING6, f).withProperty(ModernProps.ALONG_FIRST, along);
    }

    @Override public IBlockState withRotation(IBlockState s, Rotation r) { return super.withRotation(r.ordinal() % 2 == 1 ? s.cycleProperty(ModernProps.ALONG_FIRST) : s, r); }
}

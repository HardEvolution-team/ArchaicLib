/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

/** A block that takes part in the rotation network. Method names must not equal vanilla ones (reobfuscation). */
public interface IRotor {
    enum Cog { NONE, SMALL, LARGE }

    boolean shaftTowards(IBlockAccess w, BlockPos pos, IBlockState s, EnumFacing side);

    EnumFacing.Axis rotorAxis(IBlockState s);

    /** false: the connections must be rebuilt when the state changes in place */
    default boolean sameRotation(IBlockState from, IBlockState to) { return from.getBlock() == to.getBlock() && rotorAxis(from) == rotorAxis(to); }

    default Cog cog(IBlockState s) { return Cog.NONE; }

    static Cog cogOf(IBlockState s) { return s.getBlock() instanceof IRotor ? ((IRotor) s.getBlock()).cog(s) : Cog.NONE; }

    static int along(EnumFacing.Axis a, BlockPos p) { return a == EnumFacing.Axis.X ? p.getX() : a == EnumFacing.Axis.Y ? p.getY() : p.getZ(); }
}

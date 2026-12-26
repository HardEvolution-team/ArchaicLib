/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nullable;

/** One block of a contraption; positions are relative to its anchor. */
public final class MovedBlock {
    public final BlockPos pos;
    public final IBlockState state;
    @Nullable public NBTTagCompound nbt;

    public MovedBlock(BlockPos pos, IBlockState state, @Nullable NBTTagCompound nbt) { this.pos = pos.toImmutable(); this.state = state; this.nbt = nbt; }
}

/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.display;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/** Implemented by the tile that carries text from a {@link DisplaySource} to a {@link DisplayTarget}. */
public interface Readout {
    World readoutWorld();
    BlockPos readoutPos();
    BlockPos sourceSpot();
    BlockPos targetSpot();
    /** from the tile to its source */
    EnumFacing towardsSource();
    /** the options of the source and what it notes down */
    NBTTagCompound settings();
    @Nullable default TileEntity source() { return readoutWorld().getTileEntity(sourceSpot()); }
    default IBlockState sourceState() { return readoutWorld().getBlockState(sourceSpot()); }
    @Nullable default TileEntity target() { return readoutWorld().getTileEntity(targetSpot()); }
    @Nullable default DisplayTarget targetKind() { return DisplayTarget.at(readoutWorld(), targetSpot()); }
    default boolean onFlaps() { DisplayTarget t = targetKind(); return t != null && t.flaps(); }
    default int rows() { DisplayTarget t = targetKind(); return t == null ? 1 : t.rows(this); }
    default int columns() { DisplayTarget t = targetKind(); return t == null ? 1 : t.columns(this); }
}

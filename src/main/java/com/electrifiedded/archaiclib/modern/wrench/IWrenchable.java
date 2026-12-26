/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.wrench;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** A block that a {@link WrenchItem} turns (use) or takes away (sneak and use). Server side. */
public interface IWrenchable {
    /** @return false if nothing happened */
    boolean wrenched(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumFacing side);

    /** @param hit relative to the centre of the block; for blocks where it matters */
    default boolean wrenchedAt(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumFacing side, net.minecraft.util.math.Vec3d hit) { return wrenched(w, pos, s, p, side); }

    default void sneakWrenched(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumFacing side) { WrenchItem.pickUp(w, pos, s, p); }
}

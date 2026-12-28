/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nullable;

/** What a mod says about its blocks in scenes. Register it in {@link PonderIndex#bridge}. */
public interface PonderBridge {
    /**
     * Data of the newer version onto a tile. Called for both sides, after the tile was made and whenever a scene has changed the data.
     * @param before the data before the change; null = the tile is new
     */
    void load(PonderWorld w, BlockPos p, PonderBlock b, @Nullable NBTTagCompound before, NBTTagCompound now, TileEntity t);
    /** whether it does its own work in a scene. All others only show what the scene says */
    boolean works(TileEntity t);
    /** all blocks stand where they belong: connections between them */
    default void restored(PonderWorld w) {}
}

/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;

/** A block that players can use while it moves (lever, door, chest...). See {@link MoveRules#use}. */
public interface MovingUse {
    /** both sides; client: true = tell the server */
    boolean used(EntityPlayer p, EnumHand hand, BlockPos local, EnumFacing side, EntityContraption e);
    default void touched(Entity who, BlockPos local, EntityContraption e) {}
}

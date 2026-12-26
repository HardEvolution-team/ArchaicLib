/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/** What a block does while it moves (drill, harvester, deployer...); one instance for all of them, see {@link MoveRules#part}. */
public interface MovingPart {
    default boolean active(MovingContext c) { return !c.disabled; }
    /** where it works, from the centre of the block */
    default Vec3d reach(MovingContext c) { return Vec3d.ZERO; }
    /** its place of work entered another block */
    default void visit(MovingContext c, BlockPos p) {}
    default void tick(MovingContext c) {}
    default void start(MovingContext c) {}
    default void stop(MovingContext c) {}
    default void speedChanged(MovingContext c, Vec3d before, Vec3d now) {}
    /** also called while it is off */
    default boolean ticksWhileOff() { return false; }
    /** the item that switches it off at the contraption's controls; empty = cannot be switched */
    default ItemStack switchedBy(MovingContext c) { return c.item(); }
    default void switchedOff(MovingContext c) { stop(c); }
    /** TRUE: this block in the way is no obstacle, FALSE: it is one, null: the usual rules */
    @Nullable default Boolean clears(World w, BlockPos p, IBlockState s) { return null; }
    /** client: before its tile is drawn */
    default void show(MovingContext c, TileEntity t, float partial) {}

    /** into the storage of the contraption, the rest falls down */
    static void collect(MovingContext c, ItemStack s) {
        ItemStack rest = c.contraption.storage.insert(s, false);
        if (rest.isEmpty() || c.position == null) return;
        com.electrifiedded.archaiclib.modern.world.BlockCutter.drop(c.world, c.position.x, c.position.y, c.position.z, rest, c.motion.x, c.motion.y + .05, c.motion.z);
    }
    static boolean belongs(Entity e, MovingContext c) { return e instanceof EntityContraption || e.isRidingSameEntity(c.contraption.entity) || e.getPassengers().contains(c.contraption.entity); }
}

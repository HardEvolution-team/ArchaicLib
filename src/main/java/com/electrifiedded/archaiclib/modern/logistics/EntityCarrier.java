/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.entity.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.MobEffects;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import java.util.List;
import java.util.function.Predicate;

/** Moves mobs and players that stand on a conveyor block. */
public final class EntityCarrier {
    private EntityCarrier() {}

    /** Players move themselves on their own client, everything else moves on the server. */
    public static boolean movesHere(Entity e) { return e instanceof EntityPlayer ? e.world.isRemote && ((EntityPlayer) e).isUser() : !e.world.isRemote; }

    public static boolean canCarry(Entity e) {
        return !e.isDead && !e.isRiding() && !(e instanceof EntityPlayer && (e.isSneaking() || ((EntityPlayer) e).capabilities.isFlying || ((EntityPlayer) e).isSpectator()));
    }

    /**
     * @param pos    conveyor block below the entity
     * @param facing direction of the conveyor; {@code speed} = blocks per tick towards it
     * @param climb  1 = it climbs towards {@code facing}, -1 = it falls, 0 = level
     * @param part   is there such a conveyor? Carries the entity over the end of a slope
     * @return false if another entity stands in the way
     */
    public static boolean carry(Entity e, BlockPos pos, EnumFacing facing, float speed, int climb, Predicate<BlockPos> part) {
        World w = e.world;
        if (e.posY - .25 < pos.getY()) return true;
        boolean alongX = facing.getAxis() == EnumFacing.Axis.X, player = e instanceof EntityPlayer;
        EntityLivingBase living = e instanceof EntityLivingBase ? (EntityLivingBase) e : null;
        double off = alongX ? pos.getZ() + .5 - e.posZ : pos.getX() + .5 - e.posX;
        if (Math.abs(off) > .75) return true;
        // no walking against it
        if (living != null && !player) living.addPotionEffect(new PotionEffect(MobEffects.SLOWNESS, 10, 1, false, false));

        double x = facing.getXOffset() * speed, z = facing.getZOffset() * speed, y = climb * speed;
        if (living == null || living.moveForward == 0 && living.moveStrafing == 0) {
            double centre = off * Math.min(Math.abs(speed), .1) * 4;
            if (alongX) z += centre; else x += centre;
        }

        if (Math.abs(speed) < .5f) {
            Vec3d d = new Vec3d(x, y, z).normalize().scale(.5);
            AxisAlignedBB b = e.getEntityBoundingBox().offset(d).grow(-Math.abs(d.x), -Math.abs(d.y), -Math.abs(d.z));
            List<Entity> l = w.getEntitiesWithinAABBExcludingEntity(e, b);
            l.removeIf(o -> o instanceof EntityHanging || o.getPushReaction() == EnumPushReaction.IGNORE || o.isRidingSameEntity(e));
            if (!l.isEmpty()) {
                e.motionX = e.motionY = e.motionZ = 0;
                return false;
            }
        }

        e.fallDistance = 0;
        float step = e.stepHeight;
        if (!player) e.stepHeight = 1;
        if (y > 0) {
            // down first: only what stands on something climbs
            e.move(MoverType.SELF, 0, -Math.max(y, .13), 0);
            e.move(MoverType.SELF, x, 0, z);
        } else {
            e.move(MoverType.SELF, x, 0, z);
            if (y < 0) e.move(MoverType.SELF, 0, y, 0);
        }
        e.onGround = true;
        e.stepHeight = step;

        BlockPos at = new BlockPos(e);
        if (climb == 0 || !part.test(at) && !part.test(at.down())) return true;
        if (y > 0) e.setPosition(e.posX, e.posY + y, e.posZ);
        e.motionX = x;
        e.motionY = y;
        e.motionZ = z;
        e.velocityChanged = true;
        return true;
    }
}

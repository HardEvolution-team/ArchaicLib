package com.electrifiedded.archaiclib.ai;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAIBase;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Hits enemies that come within arm's reach without stopping whatever else the mob does (working, walking,
 * running away): no attack target, no chase, no mutex. For peaceful mobs that should not simply let themselves be
 * killed. The hit itself is {@link EntityLiving#attackEntityAsMob}, so the mob needs the ATTACK_DAMAGE attribute.
 */
public class SwatNearby extends EntityAIBase {

    private final EntityLiving mob;
    private final BooleanSupplier active;
    private final Predicate<EntityLivingBase> enemy;
    private final double reach;
    private final int cooldown;
    private int nextHit;

    /** @param cooldown ticks between hits */
    public SwatNearby(EntityLiving mob, BooleanSupplier active, Predicate<EntityLivingBase> enemy, double reach, int cooldown) {
        this.mob = mob;
        this.active = active;
        this.enemy = enemy;
        this.reach = reach;
        this.cooldown = cooldown;
        setMutexBits(0);
    }

    @Override
    public boolean shouldExecute() {
        if (mob.ticksExisted < nextHit || !active.getAsBoolean()) return false;
        // only somebody who was just hurt or has an enemy close needs the search; every 5 ticks is quick enough
        nextHit = mob.ticksExisted + 5;
        EntityLivingBase best = null;
        double bd = reach * reach;
        for (EntityLivingBase e : mob.world.getEntitiesWithinAABB(EntityLivingBase.class, mob.getEntityBoundingBox().grow(reach),
                e -> e != null && e != mob && e.isEntityAlive() && enemy.test(e))) {
            double d = mob.getDistanceSq(e);
            if (d <= bd && mob.canEntityBeSeen(e)) { bd = d; best = e; }
        }
        if (best == null) return false;
        nextHit = mob.ticksExisted + cooldown;
        mob.getLookHelper().setLookPositionWithEntity(best, 60F, 60F);
        mob.attackEntityAsMob(best);
        return false;
    }
}

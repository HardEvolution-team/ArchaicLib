package com.electrifiedded.archaiclib.ai;

import net.minecraft.entity.EntityLiving;
import net.minecraft.util.math.BlockPos;

/**
 * Notices a mob that wants to walk but does not get anywhere, whatever the reason (path search that never ends,
 * a target that flips, a door frame, a goal it "reaches" without being there). It only looks at the body: ticks
 * spent walking without leaving a small circle. Changing the target or planning again does not reset it, real
 * movement and {@link #progressed()} (a block dug, a chest emptied) do.
 * <p>
 * Call {@link #walking} every tick the mob is on its way and {@link #arrived} when it is at its target; not
 * calling either for five seconds (resting, fighting) starts over.
 */
public final class WalkWatchdog {

    public enum Level {
        OK,
        /** returned once: plan the way again */
        REPLAN,
        /** returned once: drop the target, choose something else */
        GIVE_UP,
        /** returned once a second from then on: only moving the mob helps */
        RESCUE
    }

    private static final int FORGET = 100;

    private final double radius;
    private final int replan, giveUp, rescue;
    private double x, y, z;
    private int ticks;
    private int lastTick = Integer.MIN_VALUE / 2;
    private BlockPos lastArrival;

    /** @param radius circle that counts as "the same spot"; the rest are ticks of walking inside it */
    public WalkWatchdog(double radius, int replan, int giveUp, int rescue) {
        this.radius = radius;
        this.replan = replan;
        this.giveUp = giveUp;
        this.rescue = rescue;
    }

    private void anchor(EntityLiving mob) {
        x = mob.posX;
        y = mob.posY;
        z = mob.posZ;
        ticks = 0;
    }

    public Level walking(EntityLiving mob) {
        int now = mob.ticksExisted;
        if (now == lastTick) return Level.OK;
        if (now - lastTick > FORGET || now < lastTick) anchor(mob);
        lastTick = now;
        double dx = mob.posX - x, dy = mob.posY - y, dz = mob.posZ - z;
        if (dx * dx + dy * dy + dz * dz > radius * radius) {
            anchor(mob);
            return Level.OK;
        }
        ticks++;
        if (ticks == replan) return Level.REPLAN;
        if (ticks == giveUp) return Level.GIVE_UP;
        if (ticks >= rescue && (ticks - rescue) % 20 == 0) return Level.RESCUE;
        return Level.OK;
    }

    /** At {@code target}. Arriving at the same place again and again is no progress, a new place is. */
    public void arrived(BlockPos target) {
        if (target.equals(lastArrival)) return;
        lastArrival = target.toImmutable();
        ticks = 0;
    }

    /** Something got done. */
    public void progressed() {
        ticks = 0;
    }

    /** Ticks of walking on the spot so far. */
    public int ticks() {
        return ticks;
    }
}

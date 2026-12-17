package com.electrifiedded.archaiclib.modern.babaika;

import com.electrifiedded.archaiclib.modern.potion.ModernEffects;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.potion.PotionEffect;
import net.minecraft.block.BlockDoor;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.entity.ai.EntityAIDoorInteract;
import net.minecraft.entity.ai.EntityAIWanderAvoidWater;
import net.minecraft.entity.ai.RandomPositionGenerator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Arrays;

/** The original goals, on 1.12 EntityAIBase. Mutex 1 = MOVE, 2 = LOOK, target tasks use 1 = TARGET. */
final class BabaikaAI {
    private BabaikaAI() {}

    static double dist(PathPoint p, BlockPos b) {
        double x = b.getX() - p.x, y = b.getY() - p.y, z = b.getZ() - p.z;
        return Math.sqrt(x * x + y * y + z * z);
    }

    // ------------------------------------------------------------------ chase

    static final class Chase extends EntityAIBase {
        private final EntityBabaika cd;
        private final int maxSpeedReached = 3 * 20;
        private long lastCheck;
        private int ticksUntilLeave, ticksUntilNextAttack, speedUp, unseen;
        private boolean flanked;
        private EntityLivingBase previousTarget;

        Chase(EntityBabaika cd) {
            this.cd = cd;
            setMutexBits(3);
            ticksUntilLeave = cd.cfg.time_until_leave_chase * 20;
        }

        @Override
        public boolean shouldExecute() {
            if (cd.isInvisible() || cd.currentRoll != Roll.CHASE || !cd.targetIsFacingMe) return false;
            long t = cd.world.getTotalWorldTime();
            if (t - lastCheck < 20) return false;
            lastCheck = t;
            EntityLivingBase target = cd.getAttackTarget();
            if (!cd.spec.spawner.isValidTarget(target)) return false;
            if (cd.getNavigator().getPathToEntityLiving(target) != null) return true;
            return reachSq(target) >= cd.getDistanceSq(target);
        }

        @Override
        public boolean shouldContinueExecuting() {
            EntityLivingBase target = cd.getAttackTarget();
            if (cd.spec.WILD && wildFlee(target)) return false;
            if (!cd.spec.spawner.isValidTarget(target)) {
                // upstream 1.6 only vanishes when a player target was lost (a mob target dying is not a reason)
                if (!cd.spec.UPSTREAM_16 || target == null && previousTarget instanceof EntityPlayer) cd.disappear();
                return false;
            }
            previousTarget = target;
            return cd.isWithinHomeDistanceFromPosition(new BlockPos(target));
        }

        @Override
        public void startExecuting() {
            cd.setAggressive(true);
            ticksUntilNextAttack = 0;
        }

        @Override
        public void resetTask() {
            if (!cd.spec.spawner.isValidTarget(cd.getAttackTarget())) cd.setAttackTarget(null);
            speedUp = 0;
            unseen = 0;
            flanked = false;
            previousTarget = null;
            cd.setAggressive(false);
            cd.getDataManager().set(EntityBabaika.CRAWLING, false);
            cd.getNavigator().clearPath();
            cd.refreshDimensions();
        }

        @Override
        public void updateTask() {
            if (ticksUntilLeave <= 0 && !cd.targetIsFacingMe) cd.disappear();
            EntityLivingBase target = cd.getAttackTarget();
            if (!cd.spec.spawner.isValidTarget(target)) return;
            Path path = cd.getNavigator().getPath();
            fixPath(path);
            if (flank(target)) return;
            BlockPos tp = new BlockPos(target);
            boolean targetMoved = path != null && path.getFinalPathPoint() != null && dist(path.getFinalPathPoint(), tp) > 2;
            if (path == null || targetMoved || path.isFinished() && !shouldClimb(path) || cd.ticksExisted % 20 == 0) {
                path = cd.getNavigator().getPathToEntityLiving(target);
                fixPath(path);
            }
            if (path != null && !path.isFinished() && cd.canEntityBeSeen(target)) cd.playChaseSound();
            cd.getNavigator().setPath(path, cd.getSpeedModifier());
            if (!cd.isCrawling()) {
                if (cd.isAggressive()) cd.getLookHelper().setLookPositionWithEntity(target, 90f, 90f);
                else cd.getLookHelper().setLookPositionWithEntity(target, 180f, 1f);
            }
            ticksUntilNextAttack = Math.max(ticksUntilNextAttack - 1, 0);
            double d = cd.getDistanceSq(target);
            if (d <= reachSq(target) && ticksUntilNextAttack <= 0) {
                ticksUntilNextAttack = 20;
                cd.swingArm(EnumHand.MAIN_HAND);
                cd.attackEntityAsMob(target);
            }
            ticksUntilLeave--;
            if (speedUp < maxSpeedReached) speedUp++;
        }

        /**
         * Smart AI: a target that broke line of sight for 3 s and is 14+ blocks away finds it waiting ahead of
         * them, out of sight around the corner they run to (once per chase).
         */
        private boolean flank(EntityLivingBase target) {
            unseen = cd.canEntityBeSeen(target) ? 0 : unseen + 1;
            if (!cd.cfg.smart_ai || flanked || unseen < 60 || !(target instanceof EntityPlayer) || cd.getDistance(target) < 14) return false;
            flanked = true;
            Vec3d ahead = com.electrifiedded.archaiclib.modern.horror.StalkerSense.intercept(target, 40);
            BlockPos g = com.electrifiedded.archaiclib.modern.horror.StalkerSense.hiddenSpot(cd.world, (EntityPlayer) target, ahead, cd.height, 7, 14, false, 16);
            if (g == null) return false;
            cd.relocate(g);
            unseen = 0;
            return true;
        }

        /** Pale Hound: burning (5 %) or below half health (10 %) it breaks off, blinding the target with Darkness */
        private boolean wildFlee(EntityLivingBase target) {
            boolean burn = cd.isBurning() && target instanceof EntityPlayer && cd.getRNG().nextDouble() < 0.05;
            boolean hurt = !burn && cd.getHealth() <= cd.getMaxHealth() * 0.5f && cd.getRNG().nextDouble() < 0.1;
            if (!burn && !hurt) return false;
            cd.currentRoll = Roll.FLEE;
            if (target != null) target.addPotionEffect(new PotionEffect(ModernEffects.DARKNESS, 120, 1));
            return true;
        }

        private void fixPath(Path path) {
            EntityLivingBase t = cd.getAttackTarget();
            if (t == null || !shouldClimb(path)) return;
            BlockPos tp = new BlockPos(t);
            PathPoint p0 = path.getPathPointFromIndex(0);
            if (dist(p0, tp) > 0.1) path.setPoint(0, p0.cloneMove(tp.getX(), tp.getY(), tp.getZ()));
        }

        private boolean shouldClimb(Path path) {
            EntityLivingBase t = cd.getAttackTarget();
            return t != null && path != null && path.getCurrentPathLength() == 1 && new BlockPos(t).getY() > new BlockPos(cd).getY() + cd.stepHeight;
        }

        private double reachSq(EntityLivingBase t) {
            return cd.width * 4f * cd.width * 4f + t.width;
        }
    }

    // ------------------------------------------------------------------ flee

    static final class Flee extends EntityAIBase {
        private final EntityBabaika cd;
        private final double speed;
        private float ticksUntilLeave, ticksUntilFlee = 10;
        private boolean shouldLeave;
        private Path fleePath;
        private int recalc;

        Flee(EntityBabaika cd, float ticksUntilLeave, double speed) {
            this.cd = cd;
            this.ticksUntilLeave = ticksUntilLeave;
            this.speed = speed;
        }

        @Override
        public boolean shouldExecute() { return !cd.isInvisible() && cd.currentRoll == Roll.FLEE && cd.getAttackTarget() != null; }

        @Override
        public boolean shouldContinueExecuting() { return cd.currentRoll == Roll.FLEE && cd.getAttackTarget() != null; }

        @Override
        public void startExecuting() {
            setFleePath();
            shouldLeave = false;
        }

        @Override
        public void updateTask() {
            EntityLivingBase target = cd.getAttackTarget();
            if (shouldLeave && !cd.targetIsFacingMe) {
                if (cd.tryRegroup()) return;
                cd.disappear();
                return;
            }
            ticksUntilFlee--;
            if (--ticksUntilLeave < 0) shouldLeave = true;
            if (ticksUntilFlee <= 0) {
                if (fleePath == null || fleePath.isFinished()) setFleePath();
                cd.playFleeSound();
                recalc = Math.max(recalc - 1, 0);
                if (recalc == 0) {
                    recalc = 2;
                    if (!cd.getNavigator().setPath(fleePath, speed)) recalc += 2;
                }
                cd.isFleeing = true;
                cd.getDataManager().set(EntityBabaika.FLEEING, true);
            } else if (target != null) {
                cd.getLookHelper().setLookPositionWithEntity(target, 180f, 1f);
            }
        }

        private void setFleePath() {
            EntityLivingBase t = cd.getAttackTarget();
            if (t == null) return;
            Vec3d v = RandomPositionGenerator.findRandomTargetBlockAwayFrom(cd, 32, 7, t.getPositionVector());
            if (v != null) fleePath = cd.getNavigator().getPathToPos(new BlockPos(v));
        }
    }

    // ------------------------------------------------------------------ stare

    static final class Stare extends EntityAIBase {
        private final EntityBabaika cd;
        private final int lookedAtMax;
        private boolean wasNotLooking;
        private int lookedAt;

        Stare(EntityBabaika cd) {
            this.cd = cd;
            lookedAtMax = cd.spec.STARE_MIN + cd.getRNG().nextInt(cd.spec.STARE_MAX - cd.spec.STARE_MIN + 1);
        }

        @Override
        public boolean shouldExecute() { return !cd.isInvisible() && cd.spec.spawner.isValidTarget(cd.getAttackTarget()) && cd.currentRoll == Roll.STARE; }

        @Override
        public boolean shouldContinueExecuting() {
            // Pale Hound: getting hit while staring turns it into a chase
            if (cd.spec.WILD && cd.getRevengeTarget() != null) { cd.currentRoll = Roll.CHASE; return false; }
            return cd.spec.spawner.isValidTarget(cd.getAttackTarget()) && cd.currentRoll == Roll.STARE;
        }

        @Override
        public void resetTask() {
            lookedAt = 0;
            wasNotLooking = false;
            cd.pleaseStopMoving = false;
            cd.getDataManager().set(EntityBabaika.SPOTTED, false);
        }

        @Override
        public void updateTask() {
            EntityLivingBase t = cd.getAttackTarget();
            if (t == null) { cd.disappear(); return; }
            boolean looking = cd.targetIsFacingMe && t.canEntityBeSeen(cd);
            if (wasNotLooking && looking) lookedAt++;
            // smart AI: you look away, you look back - it is closer
            if (!wasNotLooking && !looking && cd.cfg.smart_ai && t instanceof EntityPlayer
                    && cd.getRNG().nextDouble() < cd.cfg.stare_creep_chance && cd.creepCloser((EntityPlayer) t, 0.6, 6)) {
                wasNotLooking = true;
                return;
            }
            if (lookedAt > lookedAtMax && (cd.spec.UPSTREAM_16 || !looking)) {
                if (!looking && cd.getRNG().nextDouble() < 0.1) cd.disappear();
                else if (cd.getRNG().nextDouble() < 0.3) cd.pickRoll(Arrays.asList(Roll.CHASE, Roll.FLEE));
            }
            if (!looking) {
                cd.pleaseStopMoving = false;
                cd.getNavigator().tryMoveToEntityLiving(t, 1.0);
            } else {
                cd.pleaseStopMoving = true;
                cd.getNavigator().clearPath();
                cd.motionX = cd.motionY = cd.motionZ = 0;
            }
            cd.getLookHelper().setLookPositionWithEntity(t, 10f, cd.getVerticalFaceSpeed());
            wasNotLooking = !looking;
        }
    }

    // ------------------------------------------------------------------ small ones

    /**
     * Smart AI stalking (replaces the blind stroll): picks the nearest player and creeps from cover to cover
     * where no player can see it, freezes the moment it is glimpsed, snuffs torches as it passes, follows
     * noises when nobody is near, peeks out now and then to be spotted, and walks up behind a player who keeps
     * their back turned (TargetTooClose then turns it into a chase).
     */
    static final class Creep extends EntityAIBase {
        private final EntityBabaika cd;
        private EntityPlayer victim;
        private BlockPos noise;
        private int repath, frozen, peekCd, douseCd, waited;

        Creep(EntityBabaika cd) {
            this.cd = cd;
            setMutexBits(3);
            peekCd = 400 + cd.getRNG().nextInt(600);
            douseCd = 100;
        }

        private boolean active() { return !cd.isInvisible() && cd.currentRoll == Roll.STROLL && cd.getAttackTarget() == null; }

        private EntityPlayer pick() {
            return cd.world.getClosestPlayer(cd.posX, cd.posY, cd.posZ, 80, cd.spec.spawner::isValidPlayer);
        }

        @Override
        public boolean shouldExecute() {
            if (!active()) return false;
            victim = pick();
            if (victim != null) return true;
            com.electrifiedded.archaiclib.modern.horror.Hearing.Noise n = com.electrifiedded.archaiclib.modern.horror.Hearing.heard(cd.world, cd.getPositionVector(), cd.cfg.hearing_range, 200);
            noise = n == null ? null : n.pos;
            return noise != null;
        }

        @Override
        public boolean shouldContinueExecuting() { return active() && (victim != null && cd.spec.spawner.isValidPlayer(victim) || noise != null); }

        @Override
        public void startExecuting() { repath = 0; frozen = 0; waited = 0; }

        @Override
        public void resetTask() { victim = null; noise = null; cd.getNavigator().clearPath(); }

        @Override
        public void updateTask() {
            if (victim == null || cd.ticksExisted % 40 == 0) { EntityPlayer p = pick(); if (p != null) { victim = p; noise = null; } }
            if (victim == null) { followNoise(); return; }
            if (!cd.spec.spawner.isValidPlayer(victim)) { victim = null; return; }

            // glimpsed in the corner of their eye: stand stock still and stare back
            if (com.electrifiedded.archaiclib.modern.horror.StalkerSense.seenBy(victim, cd, 60)) {
                cd.getNavigator().clearPath();
                cd.motionX = cd.motionZ = 0;
                cd.getLookHelper().setLookPositionWithEntity(victim, 10f, cd.getVerticalFaceSpeed());
                // watched for long: slip back into cover
                if (++frozen > 100 && cd.getRNG().nextInt(40) == 0) {
                    BlockPos g = com.electrifiedded.archaiclib.modern.horror.StalkerSense.hiddenSpot(cd.world, victim, cd.getPositionVector(), cd.height, 10, 28, false, 10);
                    if (g != null) { cd.getNavigator().tryMoveToXYZ(g.getX() + 0.5, g.getY(), g.getZ() + 0.5, 1.0); frozen = 0; }
                }
                return;
            }
            frozen = 0;

            if (cd.cfg.douse_lights && --douseCd <= 0) {
                douseCd = 120 + cd.getRNG().nextInt(240);
                if (com.electrifiedded.archaiclib.modern.horror.StalkerSense.lit(cd.world, new BlockPos(cd), 6))
                    com.electrifiedded.archaiclib.modern.horror.StalkerSense.snuffLights(cd.world, cd, new BlockPos(cd), 5, 1);
            }

            double d = cd.getDistance(victim);
            double near = cd.spec.TOO_CLOSE + 4;
            if (d <= near) {
                cd.getLookHelper().setLookPositionWithEntity(victim, 10f, cd.getVerticalFaceSpeed());
                waited++;
                boolean backTurned = !com.electrifiedded.archaiclib.modern.horror.StalkerSense.inCone(victim, cd.getPositionEyes(1f), 100);
                if (waited > 200 && backTurned) { cd.getNavigator().tryMoveToEntityLiving(victim, 1.0); return; }
                if (--peekCd <= 0) {
                    // step out where they will see it when they turn round
                    peekCd = 600 + cd.getRNG().nextInt(900);
                    BlockPos g = com.electrifiedded.archaiclib.modern.horror.StalkerSense.revealSpot(cd.world, victim, cd.height, near - 4, near + 4, 12);
                    if (g != null) cd.getNavigator().tryMoveToXYZ(g.getX() + 0.5, g.getY(), g.getZ() + 0.5, 1.0);
                    return;
                }
                if (cd.getNavigator().noPath()) cd.getNavigator().clearPath();
                return;
            }
            waited = 0;
            if (--repath > 0 && !cd.getNavigator().noPath()) return;
            repath = 30 + cd.getRNG().nextInt(30);
            BlockPos g = com.electrifiedded.archaiclib.modern.horror.StalkerSense.hiddenSpot(cd.world, victim, cd.getPositionVector(), cd.height, near, Math.max(near + 2, d), true, 14);
            if (g != null) cd.getNavigator().tryMoveToXYZ(g.getX() + 0.5, g.getY(), g.getZ() + 0.5, 1.0);
            else if (d > 40) cd.getNavigator().tryMoveToEntityLiving(victim, 1.0);
        }

        private void followNoise() {
            if (noise == null) return;
            if (cd.getNavigator().noPath() && !cd.getNavigator().tryMoveToXYZ(noise.getX() + 0.5, noise.getY(), noise.getZ() + 0.5, 1.0)
                    || cd.getDistanceSq(noise) < 4) noise = null;
        }
    }

    static final class BreakInvis extends EntityAIBase {
        private final EntityBabaika cd;
        BreakInvis(EntityBabaika cd) { this.cd = cd; }
        @Override public boolean shouldExecute() { return cd.isInvisible() && !cd.targetIsFacingMe; }
        @Override public boolean shouldContinueExecuting() { return false; }
        @Override public void startExecuting() { cd.setInvisible(false); }
    }

    static final class Stroll extends EntityAIWanderAvoidWater {
        private final EntityBabaika cd;
        Stroll(EntityBabaika cd, double speed) { super(cd, speed); this.cd = cd; }
        @Override public boolean shouldExecute() {
            // Pale Hound: a wounded hound stops wandering and runs
            if (cd.spec.WILD && cd.currentRoll == Roll.STROLL && cd.getHealth() <= cd.getMaxHealth() * 0.5f) { cd.currentRoll = Roll.FLEE; return false; }
            return cd.currentRoll == Roll.STROLL && super.shouldExecute();
        }
        @Override public boolean shouldContinueExecuting() { return cd.currentRoll == Roll.STROLL && super.shouldContinueExecuting(); }
    }

    /** Hydra's stroll: drifts to a random spot within 4 blocks of the nearest player in 64, else wanders; 2 s rest after each walk */
    static final class Stalk extends EntityAIBase {
        private final EntityBabaika cd;
        private final double speed;
        private int cooldown;

        Stalk(EntityBabaika cd, double speed) { this.cd = cd; this.speed = speed; setMutexBits(1); }

        @Override
        public boolean shouldExecute() {
            if (cd.currentRoll != Roll.STROLL || cd.getAttackTarget() != null) return false;
            if (cooldown > 0) { cooldown--; return false; }
            EntityPlayer p = cd.world.getClosestPlayerToEntity(cd, 64);
            if (cd.spec.spawner.isValidTarget(p)) {
                double x = p.posX + (cd.getRNG().nextDouble() - 0.5) * 8, z = p.posZ + (cd.getRNG().nextDouble() - 0.5) * 8;
                if (cd.getNavigator().tryMoveToXYZ(x, p.posY, z, speed)) return true;
            }
            Vec3d v = RandomPositionGenerator.findRandomTarget(cd, 16, 7);
            return v != null && cd.getNavigator().tryMoveToXYZ(v.x, v.y, v.z, speed);
        }

        @Override
        public boolean shouldContinueExecuting() { return cd.currentRoll == Roll.STROLL && cd.getAttackTarget() == null && !cd.getNavigator().noPath(); }

        @Override
        public void resetTask() { cd.getNavigator().clearPath(); cooldown = 40; }
    }

    /** PaleHoundBreakBlocksGoal: whatever fragile block it bumps into (glass, panes, bars, fences, gates, slabs, doors, trapdoors) breaks */
    static final class BreakBlocks extends EntityAIBase {
        private final EntityBabaika cd;
        BreakBlocks(EntityBabaika cd) { this.cd = cd; }

        @Override public boolean shouldExecute() { return cd.collidedHorizontally; }
        @Override public boolean shouldContinueExecuting() { return false; }

        @Override
        public void startExecuting() {
            if (!net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(cd.world, cd)) return;
            net.minecraft.util.math.AxisAlignedBB bb = cd.getEntityBoundingBox().grow(0.2);
            for (BlockPos p : BlockPos.getAllInBoxMutable(new BlockPos(bb.minX, bb.minY, bb.minZ), new BlockPos(bb.maxX, bb.maxY, bb.maxZ))) {
                net.minecraft.block.Block b = cd.world.getBlockState(p).getBlock();
                if (b == Blocks.IRON_DOOR || b == Blocks.IRON_TRAPDOOR || !fragile(b)) continue;
                boolean wooden = b instanceof net.minecraft.block.BlockFence || b instanceof net.minecraft.block.BlockFenceGate
                        || b instanceof net.minecraft.block.BlockTrapDoor || b instanceof BlockDoor;
                cd.world.destroyBlock(p.toImmutable(), true);
                if (wooden) cd.playSound(SoundEvents.ENTITY_ZOMBIE_BREAK_DOOR_WOOD, 1f, 1f);
            }
        }

        private static boolean fragile(net.minecraft.block.Block b) {
            return b instanceof net.minecraft.block.BlockGlass || b instanceof net.minecraft.block.BlockStainedGlass
                    || b instanceof net.minecraft.block.BlockPane || b instanceof net.minecraft.block.BlockFence
                    || b instanceof net.minecraft.block.BlockFenceGate || b instanceof net.minecraft.block.BlockSlab
                    || b instanceof net.minecraft.block.BlockTrapDoor || b instanceof BlockDoor;
        }
    }

    /** CustomHurtByTargetGoal: fights back, but mid-chase/flee only with a 20 % chance per check; forgets a player after time_until_leave ticks, a mob after 300 */
    static final class HurtBy extends net.minecraft.entity.ai.EntityAIHurtByTarget {
        private final EntityBabaika cd;
        HurtBy(EntityBabaika cd) { super(cd, false); this.cd = cd; }

        @Override
        public boolean shouldExecute() {
            if ((cd.currentRoll == Roll.CHASE || cd.currentRoll == Roll.FLEE) && cd.getRNG().nextDouble() >= 0.2) return false;
            return super.shouldExecute();
        }

        @Override
        public void startExecuting() {
            super.startExecuting();
            unseenMemoryTicks = cd.getRevengeTarget() instanceof EntityPlayer ? cd.cfg.time_until_leave : 300;
        }
    }

    /** BreakDoorGoal with the configurable break time (vanilla 1.12 hardcodes 240 ticks), any difficulty */
    static final class BreakDoor extends EntityAIDoorInteract {
        private int breakingTime, prevProgress = -1;

        BreakDoor(EntityBabaika cd) { super(cd); }

        private int total() { return ((EntityBabaika) entity).cfg.break_door_time * 20; }

        @Override
        public boolean shouldExecute() {
            if (!super.shouldExecute()) return false;
            if (!net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(entity.world, entity)
                    || !doorBlock.canEntityDestroy(entity.world.getBlockState(doorPosition), entity.world, doorPosition, entity)
                    || !net.minecraftforge.event.ForgeEventFactory.onEntityDestroyBlock(entity, doorPosition, entity.world.getBlockState(doorPosition)))
                return false;
            return !BlockDoor.isOpen(entity.world, doorPosition);
        }

        @Override
        public void startExecuting() { super.startExecuting(); breakingTime = 0; }

        @Override
        public boolean shouldContinueExecuting() {
            return breakingTime <= total() && !BlockDoor.isOpen(entity.world, doorPosition) && entity.getDistanceSq(doorPosition) < 4;
        }

        @Override
        public void resetTask() {
            super.resetTask();
            entity.world.sendBlockBreakProgress(entity.getEntityId(), doorPosition, -1);
        }

        @Override
        public void updateTask() {
            super.updateTask();
            if (entity.getRNG().nextInt(20) == 0) entity.world.playEvent(1019, doorPosition, 0);
            breakingTime++;
            int p = (int) ((float) breakingTime / total() * 10f);
            if (p != prevProgress) { entity.world.sendBlockBreakProgress(entity.getEntityId(), doorPosition, p); prevProgress = p; }
            if (breakingTime == total()) {
                entity.world.setBlockToAir(doorPosition);
                entity.world.playEvent(1021, doorPosition, 0);
                entity.world.playEvent(2001, doorPosition, net.minecraft.block.Block.getIdFromBlock(doorBlock));
            }
        }
    }

    // ------------------------------------------------------------------ targeting

    /** NearestAttackableTargetGoal base: start sets the target, stop clears it (TargetGoal.stop) */
    abstract static class Target extends EntityAIBase {
        final EntityBabaika cd;
        EntityLivingBase target;

        Target(EntityBabaika cd) { this.cd = cd; setMutexBits(1); }

        @Override public void startExecuting() { cd.setAttackTarget(target); }
        @Override public boolean shouldContinueExecuting() { return cd.spec.spawner.isValidTarget(target) && cd.getAttackTarget() == target; }
        @Override public void resetTask() { cd.setAttackTarget(null); target = null; }
    }

    static final class TargetTooClose extends Target {
        private final float distance;

        TargetTooClose(EntityBabaika cd, float distance) { super(cd); this.distance = distance; }

        @Override
        public boolean shouldExecute() {
            if (cd.isInvisible()) return false;
            EntityPlayer p = cd.world.getClosestPlayerToEntity(cd, distance);
            if (!cd.spec.spawner.isValidTarget(p)) return false;
            target = p;
            return true;
        }

        @Override
        public void startExecuting() {
            cd.setAggressive(true);
            cd.currentRoll = Roll.CHASE;
            super.startExecuting();
        }
    }

    static final class TargetSeesMe extends Target {
        TargetSeesMe(EntityBabaika cd) { super(cd); }

        @Override
        public boolean shouldExecute() {
            if (cd.isInvisible()) return false;
            target = cd.world.getClosestPlayer(cd.posX, cd.posY, cd.posZ, 128, cd.spec.spawner::isValidTarget);
            return cd.spec.spawner.isValidTarget(target) && cd.isLookingAtMe(target, true);
        }

        @Override
        public void startExecuting() {
            cd.setAttackTarget(target);
            cd.getDataManager().set(EntityBabaika.SPOTTED, true);
            if (target != null) cd.pickRoll(Arrays.asList(Roll.CHASE, Roll.STARE, Roll.STARE, Roll.FLEE));
            super.startExecuting();
        }
    }
}

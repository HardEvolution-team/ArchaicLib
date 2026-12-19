package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.pathfinding.Path;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Movement brain for horror hunters (2.17.64): what a scary pursuer needs on top of pathing, without
 * breaking or placing blocks.
 * <ul>
 *     <li>wall climbing - only where it leads somewhere: the goal is above, or the obstacle has a top within
 *     {@link #maxWall} blocks (no more scaling a wall "into nowhere");</li>
 *     <li>ladders and vines are climbed even without bumping into them, in both directions;</li>
 *     <li>low gaps: when the cell ahead is free at the feet but blocked above, {@link #gapAhead()} tells a
 *     crawling mob to crawl, and no climbing starts there;</li>
 *     <li>real swimming: fast steering towards the next path point / target, dives after a target below,
 *     jumps out onto banks, no drowning slow walk on the bottom;</li>
 *     <li>overhang mantle: under a ceiling while climbing (the "pillar + 8 blocks around it" trick) it reaches
 *     around the lip and pulls itself onto the ledge (short hop, cooldown);</li>
 *     <li>stuck watchdog: repath, hop and side step, look for an opening towards the goal, mantle; the level
 *     is exposed by {@link #stuckLevel()} so AI can flank/teleport when even that fails.</li>
 * </ul>
 * Use: a field {@code hm = new HunterMobility(this)}, {@code createNavigator} returns {@link HunterNavigate},
 * {@code isOnLadder() { return hm.onLadder(super.isOnLadder()); }} and {@code hm.tick()} on the server before
 * {@code super.onUpdate()}.
 */
public class HunterMobility {
    private final EntityLiving mob;
    /** speed multiplier in water (1 = about a sprint-swimming player) */
    public double swimSpeed = 1.0;
    public boolean canClimb = true, canSwim = true, canMantle = true;
    /** highest wall it starts climbing when the goal is not above it */
    public int maxWall = 8;
    /** free height it needs to stand (1 for crawlers) */
    public int minClear;
    /** extra condition for climbing (e.g. not while crawling) */
    public Supplier<Boolean> climbGate = () -> true;
    /** whether it is actively hunting (straight approach when the path ran out); default: has an attack target */
    public Supplier<Boolean> pursuing;
    /** goal override; null = path end / attack target */
    public Supplier<Vec3d> goalOverride;

    private boolean climbing, gap;
    private int ceilingTicks, mantleCd, windowTicks, stuck, openCd, bumpTicks, noPathTicks;
    private double wx, wy, wz;

    public HunterMobility(EntityLiving mob) {
        this.mob = mob;
        this.minClear = Math.max(1, MathHelper.ceil(mob.height));
        this.pursuing = () -> mob.getAttackTarget() != null;
    }

    public HunterMobility swim(double s) { swimSpeed = s; return this; }
    public HunterMobility clear(int c) { minClear = c; return this; }

    public boolean isClimbing() { return climbing; }
    public boolean gapAhead() { return gap; }
    public int stuckLevel() { return stuck; }

    /** for isOnLadder: real ladders/vines, or a wall it decided to climb */
    public boolean onLadder(boolean vanilla) { return vanilla || climbing; }

    // ------------------------------------------------------------------ goals

    @Nullable
    public Vec3d finalGoal() {
        if (goalOverride != null) {
            Vec3d v = goalOverride.get();
            if (v != null) return v;
        }
        EntityLivingBase t = mob.getAttackTarget();
        if (t != null && t.isEntityAlive()) return t.getPositionVector();
        Path p = mob.getNavigator().getPath();
        if (p != null && p.getFinalPathPoint() != null)
            return new Vec3d(p.getFinalPathPoint().x + 0.5, p.getFinalPathPoint().y, p.getFinalPathPoint().z + 0.5);
        return null;
    }

    @Nullable
    public Vec3d nextGoal() {
        Path p = mob.getNavigator().getPath();
        if (p != null && !p.isFinished()) return p.getVectorFromIndex(mob, p.getCurrentPathIndex());
        return finalGoal();
    }

    // ------------------------------------------------------------------ tick

    /** server side, every tick, before super.onUpdate() */
    public void tick() {
        if (mob.world.isRemote || mob.isRiding()) return;
        if (mantleCd > 0) mantleCd--;
        if (openCd > 0) openCd--;
        Vec3d fin = finalGoal(), next = nextGoal();
        BlockPos feet = new BlockPos(mob.posX, mob.posY + 0.1, mob.posZ);
        EnumFacing dir = dirTo(next != null ? next : fin);
        gap = dir != null && free(feet.offset(dir), 1) && !passable(feet.offset(dir).up());

        boolean wet = mob.isInWater() || mob.isInLava();
        if (wet && canSwim) swim(next != null ? next : fin, fin);

        // climbing: only after pressing into the wall for a few ticks, and only when the path does not simply
        // go around it (corner clipping used to start climbs on walls it was rounding)
        boolean goalUp = fin != null && fin.y > mob.posY + 0.9;
        bumpTicks = mob.collidedHorizontally ? bumpTicks + 1 : 0;
        boolean hasPath = !mob.getNavigator().noPath();
        boolean pathUp = hasPath && next != null && next.y > mob.posY + 0.6;
        boolean wantClimb = false;
        if (canClimb && climbGate.get() && fin != null && mob.collidedHorizontally && !gap && !wet
                && (climbing || bumpTicks >= 3)) {
            boolean worth = goalUp || pathUp || !hasPath || stuck > 0;
            wantClimb = worth && (goalUp || dir != null && wallTop(feet.offset(dir)) <= maxWall);
        }
        climbing = wantClimb;
        // no path for a while (target on a pillar, behind a wall): walk straight at it, the wall gets climbed
        noPathTicks = hasPath ? 0 : noPathTicks + 1;
        if (fin != null && noPathTicks > 10 && pursuing.get() && !wet
                && mob.getDistanceSq(fin.x, fin.y, fin.z) > 2.0)
            mob.getMoveHelper().setMoveTo(fin.x, fin.y, fin.z, 1.0);
        // ladders / vines: up and down without bumping into anything
        if (!climbing && fin != null && onLadderBlock(feet)) {
            double dy = fin.y - mob.posY;
            if (dy > 0.6) mob.motionY = Math.max(mob.motionY, 0.2);
            else if (dy < -0.6) mob.motionY = Math.min(mob.motionY, -0.15);
            mob.fallDistance = 0;
        }

        // overhang: pressed into a ceiling while climbing
        if (climbing && !mob.onGround && (mob.collidedVertically || !free(new BlockPos(mob.posX, mob.posY + mob.height + 0.3, mob.posZ), 1)))
            ceilingTicks++;
        else ceilingTicks = Math.max(0, ceilingTicks - 1);
        if (ceilingTicks > 6 && canMantle && mantleCd <= 0 && fin != null) {
            if (mantle(fin, reachUp(), 2)) ceilingTicks = 0;
            else mantleCd = 20;
        }

        // the watchdog only judges a mob that is trying to move; standing still on purpose (stare, freeze,
        // peek, ambush) used to be "stuck" and got hops, side steps and teleports
        boolean intends = hasPath || mob.getMoveHelper().isUpdating() || noPathTicks > 10 && pursuing.get();
        if (intends) watchdog(fin, feet, goalUp);
        else { stuck = 0; windowTicks = 0; wx = mob.posX; wy = mob.posY; wz = mob.posZ; }
    }

    private void swim(@Nullable Vec3d steer, @Nullable Vec3d fin) {
        mob.fallDistance = 0;
        boolean headIn = mob.world.getBlockState(new BlockPos(mob.posX, mob.posY + mob.getEyeHeight(), mob.posZ)).getMaterial().isLiquid();
        if (steer == null) {
            if (headIn) mob.motionY += 0.04;
            return;
        }
        double dx = steer.x - mob.posX, dz = steer.z - mob.posZ, l = Math.sqrt(dx * dx + dz * dz);
        if (l > 0.2) {
            double acc = 0.05 * swimSpeed, cap = 0.3 * swimSpeed;
            mob.motionX += dx / l * acc;
            mob.motionZ += dz / l * acc;
            double h = Math.sqrt(mob.motionX * mob.motionX + mob.motionZ * mob.motionZ);
            if (h > cap) { mob.motionX *= cap / h; mob.motionZ *= cap / h; }
            float yaw = (float) (MathHelper.atan2(dz, dx) * 180 / Math.PI) - 90f;
            mob.rotationYaw = mob.renderYawOffset = mob.rotationYawHead = yaw;
        }
        double dy = (fin != null ? fin.y : steer.y) - mob.posY;
        if (dy < -1.5 && l < 12) mob.motionY = Math.max(-0.25, mob.motionY - 0.04 * swimSpeed); // dive after it
        else if (headIn || dy > 0.5) mob.motionY = Math.min(0.3, mob.motionY + 0.05 * swimSpeed);
        if (mob.collidedHorizontally) mob.motionY = Math.max(mob.motionY, 0.36); // out onto the bank
    }

    private void watchdog(@Nullable Vec3d fin, BlockPos feet, boolean goalUp) {
        if (fin == null || mob.getDistanceSq(fin.x, fin.y, fin.z) < 6.25) {
            stuck = 0;
            windowTicks = 0;
            return;
        }
        if (++windowTicks < 20) return;
        windowTicks = 0;
        double moved = (mob.posX - wx) * (mob.posX - wx) + (mob.posY - wy) * (mob.posY - wy) + (mob.posZ - wz) * (mob.posZ - wz);
        wx = mob.posX; wy = mob.posY; wz = mob.posZ;
        if (moved > 0.4 * 0.4) { stuck = 0; return; }
        stuck++;
        switch (stuck) {
            case 1:
                mob.getNavigator().clearPath();
                break;
            case 2:
                if (mob.onGround || mob.isInWater()) {
                    mob.motionY = 0.42;
                    double dx = fin.x - mob.posX, dz = fin.z - mob.posZ, l = Math.sqrt(dx * dx + dz * dz) + 1e-3;
                    double a = Math.atan2(dz, dx) + (mob.getRNG().nextDouble() - 0.5) * 1.6; // roughly towards it
                    mob.motionX += Math.cos(a) * 0.2;
                    mob.motionZ += Math.sin(a) * 0.2;
                }
                if (!goalUp) seekOpening(fin, feet);
                break;
            default:
                if (canMantle && mantleCd <= 0 && mantle(fin, reachUp(), 3)) break;
                if (!goalUp && seekOpening(fin, feet)) break;
                mob.getNavigator().clearPath();
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Pulls itself onto the nearest standable ledge up to {@code maxUp} blocks higher that brings it closer to
     * the goal and that it can reach around the lip (a free column next to the ledge from its feet up).
     */
    public boolean mantle(Vec3d goal, int maxUp, int radius) {
        BlockPos base = new BlockPos(mob.posX, mob.posY + 0.1, mob.posZ);
        double best = goal.squareDistanceTo(mob.posX, mob.posY, mob.posZ) - 1;
        BlockPos pick = null;
        for (int dy = 1; dy <= maxUp; dy++)
            for (int dx = -radius; dx <= radius; dx++)
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos p = base.add(dx, dy, dz);
                    if (!standable(p)) continue;
                    double d = goal.squareDistanceTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
                    if (d >= best || !reachable(base, p)) continue;
                    best = d;
                    pick = p;
                }
        if (pick == null) return false;
        mob.getNavigator().clearPath();
        mob.setPositionAndUpdate(pick.getX() + 0.5, pick.getY(), pick.getZ() + 0.5);
        mob.motionX = mob.motionY = mob.motionZ = 0;
        mob.fallDistance = 0;
        mantleCd = 50;
        stuck = 0;
        return true;
    }

    private int reachUp() { return Math.max(minClear, MathHelper.ceil(mob.height)) + 2; }

    private boolean reachable(BlockPos base, BlockPos p) {
        for (EnumFacing f : EnumFacing.HORIZONTALS) {
            BlockPos c = p.offset(f);
            if (Math.abs(c.getX() - base.getX()) > 1 || Math.abs(c.getZ() - base.getZ()) > 1) continue;
            boolean ok = true;
            for (int y = base.getY(); y < p.getY() + minClear && ok; y++) ok = passable(new BlockPos(c.getX(), y, c.getZ()));
            if (ok && (c.getX() == base.getX() && c.getZ() == base.getZ() || free(new BlockPos(c.getX(), base.getY(), c.getZ()), 1))) return true;
        }
        return false;
    }

    /** walks to a free cell within 4 blocks whose neighbour towards the goal is free too (a hole in the wall) */
    private boolean seekOpening(Vec3d goal, BlockPos feet) {
        if (openCd > 0) return false;
        openCd = 40;
        EnumFacing g = dirTo(goal);
        if (g == null) return false;
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++)
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos p = feet.add(dx, dy, dz), q = p.offset(g);
                    if (!free(p, minClear) || !free(q, minClear) || !free(q.offset(g), minClear) || passable(q.down()) && passable(q.down(2))) continue;
                                        double d = p.distanceSq(feet) + q.offset(g).distanceSq(goal.x, goal.y, goal.z) * 0.25;
                    if (d < bd) { bd = d; best = q.offset(g); }
                }
        return best != null && mob.getNavigator().tryMoveToXYZ(best.getX() + 0.5, best.getY(), best.getZ() + 0.5, 1.0);
    }

    @Nullable
    private EnumFacing dirTo(@Nullable Vec3d v) {
        if (v == null) return null;
        double dx = v.x - mob.posX, dz = v.z - mob.posZ;
        if (dx * dx + dz * dz < 0.04) return null;
        return EnumFacing.getFacingFromVector((float) dx, 0, (float) dz);
    }

    /** blocks from the feet up to the first spot free for standing, in the column in front; 99 = none */
    private int wallTop(BlockPos front) {
        for (int y = 1; y <= maxWall + 1; y++)
            if (free(front.up(y), minClear) && !passable(front.up(y - 1))) return y;
        return 99;
    }

    private boolean onLadderBlock(BlockPos p) {
        IBlockState s = mob.world.getBlockState(p);
        return s.getBlock().isLadder(s, mob.world, p, mob);
    }

    public boolean standable(BlockPos p) {
        IBlockState below = mob.world.getBlockState(p.down());
        return below.getMaterial().blocksMovement() && below.getMaterial() != Material.LAVA && free(p, minClear);
    }

    /** {@code h} cells from p up have no collision and no lava */
    public boolean free(BlockPos p, int h) {
        for (int i = 0; i < h; i++) if (!passable(p.up(i))) return false;
        return true;
    }

    public boolean passable(BlockPos p) {
        IBlockState s = mob.world.getBlockState(p);
        if (s.getMaterial() == Material.LAVA) return false;
        AxisAlignedBB bb = s.getCollisionBoundingBox(mob.world, p);
        return bb == null || bb == net.minecraft.block.Block.NULL_AABB || bb.maxY <= 0.25;
    }
}

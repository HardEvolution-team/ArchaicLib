package com.electrifiedded.archaiclib.modern.horror;

import net.minecraft.block.Block;
import net.minecraft.block.BlockTorch;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Random;

/**
 * What a stalker needs to be clever rather than omniscient: the player's camera cone, line of sight, ground
 * spots the player cannot see (to creep closer unseen), spots out of view but in line of sight (so the creature
 * is there when the player turns round), standing behind the player, aiming at where a runner will be, and
 * putting out the torches around a victim. Server side, cheap (a few ray casts per call).
 */
public final class StalkerSense {
    private static final Random RND = new Random();

    private StalkerSense() {}

    // ------------------------------------------------------------------ vision

    /** clear line between the player's eyes and the point (blocks with collision stop it, glass included) */
    public static boolean canSee(EntityPlayer p, Vec3d pt) {
        RayTraceResult r = p.world.rayTraceBlocks(p.getPositionEyes(1f), pt, false, true, false);
        return r == null || r.typeOfHit != RayTraceResult.Type.BLOCK;
    }

    /** the point lies inside the player's view cone (half angle in degrees), occlusion ignored */
    public static boolean inCone(EntityPlayer p, Vec3d pt, double halfFovDeg) {
        Vec3d eye = p.getPositionEyes(1f);
        Vec3d to = pt.subtract(eye);
        double len = to.length();
        if (len < 1e-3) return true;
        return p.getLook(1f).dotProduct(to.scale(1 / len)) >= Math.cos(Math.toRadians(halfFovDeg));
    }

    /** in the cone and not hidden behind blocks */
    public static boolean inView(EntityPlayer p, Vec3d pt, double halfFovDeg) {
        return inCone(p, pt, halfFovDeg) && canSee(p, pt);
    }

    /** the player can see the entity's head or its middle (half a body behind a corner still counts) */
    public static boolean seenBy(EntityPlayer p, Entity e, double halfFovDeg) {
        if (p.isSpectator()) return false;
        Vec3d head = new Vec3d(e.posX, e.posY + e.height * 0.9, e.posZ);
        Vec3d mid = new Vec3d(e.posX, e.posY + e.height * 0.5, e.posZ);
        return inView(p, head, halfFovDeg) || inView(p, mid, halfFovDeg);
    }

    /** some non-spectator player within range sees the entity */
    public static EntityPlayer watcher(Entity e, double range, double halfFovDeg) {
        for (EntityPlayer p : e.world.playerEntities)
            if (p.getDistanceSq(e) <= range * range && seenBy(p, e, halfFovDeg)) return p;
        return null;
    }

    /** a creature of this height standing at pos would be seen by any player within range */
    public static boolean exposed(World w, BlockPos pos, float height, double range, double halfFovDeg) {
        Vec3d head = new Vec3d(pos.getX() + 0.5, pos.getY() + height * 0.9, pos.getZ() + 0.5);
        Vec3d mid = new Vec3d(pos.getX() + 0.5, pos.getY() + height * 0.5, pos.getZ() + 0.5);
        for (EntityPlayer p : w.playerEntities) {
            if (p.isSpectator() || p.getDistanceSq(pos) > range * range) continue;
            if (inView(p, head, halfFovDeg) || inView(p, mid, halfFovDeg)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ spots

    /** a solid-topped block below with {@code height} free blocks above it, searched down/up from start */
    public static BlockPos ground(World w, BlockPos start, int range, float height) {
        int h = Math.max(1, MathHelper.ceil(height));
        for (int d = 0; d <= range * 2; d++) {
            int dy = (d & 1) == 0 ? -(d >> 1) : (d + 1) >> 1;
            BlockPos p = start.up(dy);
            if (p.getY() < 1 || p.getY() > 254) continue;
            if (stand(w, p, h)) return p;
        }
        return null;
    }

    public static boolean stand(World w, BlockPos p, int h) {
        if (!w.isBlockLoaded(p)) return false;
        IBlockState below = w.getBlockState(p.down());
        if (!below.isSideSolid(w, p.down(), EnumFacing.UP)) return false;
        for (int i = 0; i < h; i++) {
            BlockPos q = p.up(i);
            IBlockState s = w.getBlockState(q);
            if (s.getCollisionBoundingBox(w, q) != null || s.getMaterial().isLiquid()) return false;
        }
        return true;
    }

    /**
     * A ground spot {@code minDist..maxDist} from the player that no player can see (creeping cover).
     * {@code from} = the creature's position: with {@code closer} the spot must be nearer the player than it.
     */
    public static BlockPos hiddenSpot(World w, EntityPlayer p, Vec3d from, float height, double minDist, double maxDist, boolean closer, int tries) {
        double cur = from == null ? Double.MAX_VALUE : from.distanceTo(p.getPositionVector());
        Vec3d base = from == null ? p.getPositionVector() : from;
        for (int i = 0; i < tries; i++) {
            // half of the tries around the creature towards the player, half on a ring around the player
            double a = RND.nextDouble() * Math.PI * 2, x, z;
            if (from != null && (i & 1) == 0) {
                Vec3d dir = p.getPositionVector().subtract(base);
                double step = 3 + RND.nextDouble() * 8, side = (RND.nextDouble() - 0.5) * 10;
                Vec3d n = new Vec3d(dir.x, 0, dir.z).normalize();
                x = base.x + n.x * step - n.z * side;
                z = base.z + n.z * step + n.x * side;
            } else {
                double d = minDist + RND.nextDouble() * (maxDist - minDist);
                x = p.posX + Math.cos(a) * d;
                z = p.posZ + Math.sin(a) * d;
            }
            BlockPos g = ground(w, new BlockPos(x, base.y, z), 8, height);
            if (g == null) continue;
            double dist = Math.sqrt(p.getDistanceSq(g));
            if (dist < minDist || dist > maxDist || closer && dist > cur - 1.5) continue;
            if (!exposed(w, g, height, Math.max(64, maxDist * 2), 85)) return g;
        }
        return null;
    }

    /**
     * Out of the player's view cone (so it never pops in) but in clear line of sight: the creature is simply
     * there when the player turns round.
     */
    public static BlockPos revealSpot(World w, EntityPlayer p, float height, double minDist, double maxDist, int tries) {
        for (int i = 0; i < tries; i++) {
            double a = RND.nextDouble() * Math.PI * 2, d = minDist + RND.nextDouble() * (maxDist - minDist);
            BlockPos g = ground(w, new BlockPos(p.posX + Math.cos(a) * d, p.posY, p.posZ + Math.sin(a) * d), 12, height);
            if (g == null) continue;
            Vec3d head = new Vec3d(g.getX() + 0.5, g.getY() + height * 0.9, g.getZ() + 0.5);
            if (!inCone(p, head, 75) && canSee(p, head)) return g;
        }
        return null;
    }

    /** a ground spot behind the player's back, {@code dist} away, within +-spread degrees of straight behind */
    public static BlockPos behind(World w, EntityPlayer p, double dist, double spreadDeg, float height) {
        for (int i = 0; i < 8; i++) {
            double yaw = Math.toRadians(p.rotationYaw + 180 + (RND.nextDouble() - 0.5) * 2 * spreadDeg);
            BlockPos g = ground(w, new BlockPos(p.posX - Math.sin(yaw) * dist, p.posY, p.posZ + Math.cos(yaw) * dist), 4, height);
            if (g != null && !inCone(p, new Vec3d(g.getX() + 0.5, g.getY() + height * 0.9, g.getZ() + 0.5), 80)) return g;
        }
        return null;
    }

    /** where the target will be in {@code ticks} ticks if it keeps running (last tick's movement) */
    public static Vec3d intercept(EntityLivingBase t, double ticks) {
        double vx = t.posX - t.prevPosX, vz = t.posZ - t.prevPosZ;
        if (vx * vx + vz * vz > 1) vx = vz = 0; // teleported
        return new Vec3d(t.posX + vx * ticks, t.posY, t.posZ + vz * ticks);
    }

    // ------------------------------------------------------------------ darkness

    /**
     * Puts out (drops) up to {@code max} torches / jack o'lanterns / glowstone-free light sources a creature
     * can reach within r of c, nearest first. Respects mobGriefing. Returns how many went out.
     */
    public static int snuffLights(World w, Entity griefer, BlockPos c, int r, int max) {
        if (w.isRemote || max <= 0 || !net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(w, griefer)) return 0;
        int done = 0;
        for (int d = 0; d <= r && done < max; d++)
            for (BlockPos p : BlockPos.getAllInBoxMutable(c.add(-d, -2, -d), c.add(d, 3, d))) {
                if (Math.max(Math.abs(p.getX() - c.getX()), Math.abs(p.getZ() - c.getZ())) != d) continue;
                Block b = w.getBlockState(p).getBlock();
                if (!(b instanceof BlockTorch && b != Blocks.REDSTONE_TORCH && b != Blocks.UNLIT_REDSTONE_TORCH) && b != Blocks.LIT_PUMPKIN) continue;
                BlockPos at = p.toImmutable();
                w.destroyBlock(at, true);
                w.playSound(null, at, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.5f, 1.6f);
                if (++done >= max) break;
            }
        return done;
    }

    /** block light at the feet: a lit spot for snuffLights to bother with */
    public static boolean lit(World w, BlockPos p, int level) {
        return w.getLightFor(net.minecraft.world.EnumSkyBlock.BLOCK, p) >= level;
    }
}

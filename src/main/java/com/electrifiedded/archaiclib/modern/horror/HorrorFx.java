package com.electrifiedded.archaiclib.modern.horror;

import com.electrifiedded.archaiclib.modern.net.ModernNet;
import com.electrifiedded.archaiclib.modern.world.ModernWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Random;
import java.util.function.Function;

/**
 * Building blocks MCreator horror mods repeat in every procedure: the stalker "vanish" (teleport sound + discard +
 * smoke), "is a player looking at me" ray scans, "seen from the front" facing checks, distant ambient sounds placed
 * on the surface around a player, a mob holding a grabbed player in front of it, and spawning a mob right in front
 * of a player's face.
 */
public final class HorrorFx {
    private static final Random RND = new Random();

    private HorrorFx() {}

    /** MCreator Mth.nextDouble(RandomSource.create(), a, b) / nextInt(a, b) (inclusive) */
    public static double rnd(double a, double b) { return a + RND.nextDouble() * (b - a); }
    public static int rndInt(int a, int b) { return b <= a ? a : a + RND.nextInt(b - a + 1); }

    /**
     * Sound (pitch random in [p0, p1]) at the mob's chest, the mob removed, particle puffs (ids for
     * {@link ModernNet#particles}, each 50 at +1.5 with spread 0.4/1.0/0.4). Server side.
     */
    public static void vanish(Entity e, String sound, float vol, float p0, float p1, String... particles) {
        World w = e.world;
        if (w.isRemote) return;
        if (sound != null) ModernWorld.sound(w, e.posX, e.posY + 1.5, e.posZ, sound, SoundCategory.HOSTILE, vol, (float) rnd(p0, p1));
        e.setDead();
        for (String id : particles) ModernNet.particles(w, id, e.posX, e.posY + 1.5, e.posZ, 50, 0.4, 1.0, 0.4, 0.01);
    }

    /**
     * Intent of MCreator's "step along the player's view ray and look for the entity" loops: true when a player
     * within {@code range} looks at the entity's box (grown by {@code slack}) with no block in between.
     */
    public static EntityPlayer watcher(Entity target, double range, double slack) {
        for (EntityPlayer p : target.world.playerEntities) {
            if (p.isSpectator() || p.getDistanceSq(target) > range * range) continue;
            if (looksAt(p, target, range, slack)) return p;
        }
        return null;
    }

    /** {@code viewer}'s view ray (any entity: a mob's "is a player in front of my eyes") meets the target's box with no block between */
    public static boolean looksAt(Entity p, Entity target, double range, double slack) {
        Vec3d eye = p.getPositionEyes(1f);
        Vec3d end = eye.add(p.getLook(1f).scale(range));
        AxisAlignedBB bb = target.getEntityBoundingBox().grow(slack);
        RayTraceResult hit = bb.calculateIntercept(eye, end);
        if (hit == null && !bb.contains(eye)) return false;
        double d = hit == null ? 0 : hit.hitVec.distanceTo(eye);
        RayTraceResult block = p.world.rayTraceBlocks(eye, end, false, true, false);
        return block == null || block.typeOfHit != RayTraceResult.Type.BLOCK || block.hitVec.distanceTo(eye) >= d;
    }

    /** MCreator "IsBeingSeen": horizontal facings opposite (player in front of the mob, facing it) */
    public static boolean facingEachOther(Entity mob, Entity player) {
        return mob.getHorizontalFacing().getOpposite() == player.getHorizontalFacing();
    }

    /** random surface point within +-spread of the player (heightmap without leaves, +1.5) */
    public static void distantSound(EntityPlayer p, double spread, String id, float vol) {
        double x = p.posX + rndInt((int) -spread, (int) spread), z = p.posZ + rndInt((int) -spread, (int) spread);
        if (!p.world.isBlockLoaded(new BlockPos(x, 64, z))) return;
        int y = ModernWorld.heightNoLeaves(p.world, MathHelper.floor(x), MathHelper.floor(z));
        ModernWorld.sound(p.world, x, y + 1.5, z, id, SoundCategory.AMBIENT, vol, 1f);
    }

    /** same at the player's own height (underground variant) */
    public static void distantSoundLevel(EntityPlayer p, double spread, String id, float vol) {
        double x = p.posX + rndInt((int) -spread, (int) spread), z = p.posZ + rndInt((int) -spread, (int) spread);
        ModernWorld.sound(p.world, x, p.posY, z, id, SoundCategory.AMBIENT, vol, 1f);
    }

    /** grab: the victim pinned {@code dist} blocks in front of the holder at +yOff, looking at the holder's head */
    public static void holdInFront(EntityLiving holder, Entity victim, double dist, double yOff, double headY) {
        Vec3d look = holder.getLookVec();
        double x = holder.posX + look.x * dist, y = holder.posY + yOff, z = holder.posZ + look.z * dist;
        victim.motionX = victim.motionY = victim.motionZ = 0;
        holder.motionX = holder.motionZ = 0;
        double dx = holder.posX - x, dy = holder.posY + headY - (y + victim.getEyeHeight()), dz = holder.posZ - z;
        float yaw = (float) (MathHelper.atan2(dz, dx) * 180 / Math.PI) - 90f;
        float pitch = (float) -(MathHelper.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180 / Math.PI);
        if (victim instanceof EntityPlayerMP) ((EntityPlayerMP) victim).connection.setPlayerLocation(x, y, z, yaw, pitch);
        else victim.setLocationAndAngles(x, y, z, yaw, pitch);
        victim.velocityChanged = true;
    }

    /** a free 3-high column one block in front of the player (MCreator getLookAngle * 1) */
    public static BlockPos inFront(EntityPlayer p) {
        Vec3d look = p.getLookVec();
        return new BlockPos(p.posX + look.x, p.posY, p.posZ + look.z);
    }

    public static boolean free3(World w, BlockPos pos) {
        for (int i = 0; i < 3; i++) if (w.getBlockState(pos.up(i)).isOpaqueCube()) return false;
        return true;
    }

    /** spawn a mob facing the player one block in front of them (jumpscare); null when the column is blocked */
    public static <T extends EntityLiving> T spawnInFront(EntityPlayer p, Function<World, T> factory) {
        BlockPos pos = inFront(p);
        if (!free3(p.world, pos)) return null;
        T m = factory.apply(p.world);
        float yaw = p.rotationYaw - 180f;
        m.setLocationAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0);
        m.rotationYawHead = m.renderYawOffset = yaw;
        m.onInitialSpawn(p.world.getDifficultyForLocation(pos), null);
        p.world.spawnEntity(m);
        return m;
    }

    /** spawn on the surface at a random point within +-spread (MCreator MOTION_BLOCKING_NO_LEAVES spawns); null when that chunk is not loaded */
    public static <T extends EntityLiving> T spawnAround(EntityPlayer p, int spread, Function<World, T> factory) {
        int x = MathHelper.floor(p.posX) + rndInt(-spread, spread), z = MathHelper.floor(p.posZ) + rndInt(-spread, spread);
        if (!p.world.isBlockLoaded(new BlockPos(x, 64, z))) return null; // no sync chunk load/generation for a scare
        int y = ModernWorld.heightNoLeaves(p.world, x, z);
        T m = factory.apply(p.world);
        m.setLocationAndAngles(x + 0.5, y, z + 0.5, RND.nextFloat() * 360f, 0);
        m.onInitialSpawn(p.world.getDifficultyForLocation(new BlockPos(x, y, z)), null);
        p.world.spawnEntity(m);
        return m;
    }
}

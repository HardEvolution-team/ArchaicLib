package com.electrifiedded.archaiclib.modern.world;

import com.electrifiedded.archaiclib.legacy.sound.LegacyModSounds;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

/** 1.13-1.21 world helpers that MCreator procedures lean on, done once and cheaply. */
public final class ModernWorld {
    private ModernWorld() {}

    /** AABB.ofSize(center, s, s, s) */
    public static AxisAlignedBB box(double x, double y, double z, double size) {
        double h = size / 2;
        return new AxisAlignedBB(x - h, y - h, z - h, x + h, y + h, z + h);
    }

    /** nearest entity of a class in an AABB.ofSize cube (MCreator "nearest entity" block) */
    public static <T extends Entity> T nearest(World w, Class<T> cls, double x, double y, double z, double size, Predicate<? super T> filter) {
        List<T> list = within(w, cls, box(x, y, z, size));
        T best = null; double bd = Double.MAX_VALUE;
        for (T e : list) {
            if (filter != null && !filter.test(e)) continue;
            double d = e.getDistanceSq(x, y, z);
            if (d < bd) { bd = d; best = e; }
        }
        return best;
    }

    public static <T extends Entity> T nearest(World w, Class<T> cls, double x, double y, double z, double size) {
        return nearest(w, cls, x, y, z, size, null);
    }

    public static boolean any(World w, Class<? extends Entity> cls, double x, double y, double z, double size) {
        return !within(w, cls, box(x, y, z, size)).isEmpty();
    }

    /**
     * getEntitiesWithinAABB, but cheap for the huge boxes MCreator procedures use (NONE(Player, 1000)): players come from
     * the player list, other classes from the loaded entity list once the box spans more than 256 blocks.
     */
    @SuppressWarnings("unchecked")
    public static <T extends Entity> List<T> within(World w, Class<? extends T> cls, AxisAlignedBB bb) {
        boolean players = net.minecraft.entity.player.EntityPlayer.class.isAssignableFrom(cls);
        if (!players && bb.maxX - bb.minX <= 256 && bb.maxZ - bb.minZ <= 256) return (List<T>) w.getEntitiesWithinAABB(cls, bb);
        List<T> out = new java.util.ArrayList<>();
        for (Entity e : players ? w.playerEntities : w.loadedEntityList)
            if (cls.isInstance(e) && !e.isDead && e.getEntityBoundingBox().intersects(bb)) out.add((T) e);
        return out;
    }

    /** Heightmap.Types.MOTION_BLOCKING_NO_LEAVES: first y above the top block that blocks motion or holds fluid, leaves ignored; 0 in an unloaded chunk */
    public static int heightNoLeaves(World w, int x, int z) {
        // never load or generate a chunk for a height probe (MCreator spawns/sounds pick spots up to 80 blocks out)
        if (!w.isBlockLoaded(new BlockPos(x, 64, z))) return 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, Math.min(w.getHeight(x, z) + 1, 255), z);
        while (p.getY() > 0) {
            IBlockState s = w.getBlockState(p);
            Material m = s.getMaterial();
            if ((m.blocksMovement() || m.isLiquid()) && m != Material.LEAVES) return p.getY() + 1;
            p.setY(p.getY() - 1);
        }
        return 0;
    }

    /** Level.isDay(): overworld-like sky light not darkened */
    public static boolean isDay(World w) {
        return w.provider.isSurfaceWorld() && w.isDaytime();
    }

    /** LightningBolt.setVisualOnly(true) */
    public static void visualLightning(World w, double x, double y, double z) {
        if (!w.isRemote) w.addWeatherEffect(new EntityLightningBolt(w, x, y, z, true));
    }

    /** level.playSound by id ("man:loop", "block.lever.click"); server: broadcast, client: local */
    public static void sound(World w, double x, double y, double z, String id, SoundCategory cat, float vol, float pitch) {
        int c = id.indexOf(':');
        SoundEvent ev = LegacyModSounds.get(c < 0 ? "minecraft" : id.substring(0, c), id);
        if (ev == null) ev = SoundEvent.REGISTRY.getObject(new net.minecraft.util.ResourceLocation(id));
        if (ev == null) return;
        if (w.isRemote) w.playSound(x, y, z, ev, cat, vol, pitch, false);
        else w.playSound(null, x, y, z, ev, cat, vol, pitch);
    }

    /**
     * MCreator raycast: entity.level().clip(new ClipContext(eye, eye + look*dist, OUTLINE/COLLIDER, NONE)).getBlockPos().
     * Like 1.20 a miss returns the block at the end point (MCreator code relies on that).
     */
    public static BlockPos rayBlock(Entity e, double dist) {
        Vec3d eye = e.getPositionEyes(1f);
        Vec3d end = eye.add(e.getLook(1f).scale(dist));
        RayTraceResult r = e.world.rayTraceBlocks(eye, end, false, false, false);
        return r != null && r.typeOfHit == RayTraceResult.Type.BLOCK ? r.getBlockPos() : new BlockPos(end);
    }

    /**
     * "/spreadplayers cx cz spread range false @e[...]" for one entity: random dry surface spot inside the
     * square range around the centre. Returns false if no spot was found (entity not moved).
     */
    public static boolean spread(Entity e, double cx, double cz, double range, Random rnd) {
        World w = e.world;
        for (int i = 0; i < 64; i++) {
            double x = cx + (rnd.nextDouble() * 2 - 1) * range;
            double z = cz + (rnd.nextDouble() * 2 - 1) * range;
            int bx = MathHelper.floor(x), bz = MathHelper.floor(z);
            if (!w.isBlockLoaded(new BlockPos(bx, 64, bz))) continue;
            int y = heightNoLeaves(w, bx, bz);
            if (y <= 0) continue;
            IBlockState below = w.getBlockState(new BlockPos(bx, y - 1, bz));
            if (below.getMaterial().isLiquid() || below.getMaterial() == Material.FIRE) continue;
            e.setLocationAndAngles(bx + 0.5, y, bz + 0.5, e.rotationYaw, e.rotationPitch);
            return true;
        }
        return false;
    }
}

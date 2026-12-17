package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.MathHelper;

import java.util.Locale;

/** Entity helpers for 1.17+ calls (lookAt, navigation, damage types). */
public final class ModernMobs {
    private ModernMobs() {}

    /** Entity.lookAt(EntityAnchorArgument.Anchor.EYES, target): snaps yaw/pitch/head without interpolation */
    public static void lookAt(Entity e, double x, double y, double z) {
        double dx = x - e.posX, dy = y - (e.posY + e.getEyeHeight()), dz = z - e.posZ;
        double h = Math.sqrt(dx * dx + dz * dz);
        float pitch = MathHelper.wrapDegrees((float) -(Math.atan2(dy, h) * 180 / Math.PI));
        float yaw = MathHelper.wrapDegrees((float) (Math.atan2(dz, dx) * 180 / Math.PI) - 90f);
        e.rotationPitch = pitch; e.rotationYaw = yaw;
        e.prevRotationPitch = pitch; e.prevRotationYaw = yaw;
        e.setRotationYawHead(yaw);
        if (e instanceof EntityLivingBase) ((EntityLivingBase) e).prevRotationYawHead = yaw;
    }

    public static void moveTo(EntityLiving m, double x, double y, double z, double speed) {
        m.getNavigator().tryMoveToXYZ(x, y, z, speed);
    }

    /**
     * 1.19.4+ DamageTypes key ("in_fire", "fall", "lightning_bolt"...) -> does this 1.12 source match it.
     * Unknown keys compare against the raw 1.12 damageType.
     */
    public static boolean is(DamageSource src, String modernType) {
        String t = modernType.toLowerCase(Locale.ROOT);
        int c = t.indexOf(':'); if (c >= 0) t = t.substring(c + 1);
        String d = src.getDamageType();
        switch (t) {
            case "in_fire": return src == DamageSource.IN_FIRE;
            case "on_fire": return src == DamageSource.ON_FIRE;
            case "lava": return src == DamageSource.LAVA;
            case "hot_floor": return src == DamageSource.HOT_FLOOR;
            case "fall": return src == DamageSource.FALL;
            case "cactus": return src == DamageSource.CACTUS;
            case "drown": return src == DamageSource.DROWN;
            case "lightning_bolt": return src == DamageSource.LIGHTNING_BOLT;
            case "falling_anvil": return src == DamageSource.ANVIL;
            case "falling_block": return src == DamageSource.FALLING_BLOCK;
            case "dragon_breath": return src == DamageSource.DRAGON_BREATH;
            case "in_wall": return src == DamageSource.IN_WALL;
            case "starve": return src == DamageSource.STARVE;
            case "magic": case "indirect_magic": return src.isMagicDamage();
            case "wither": return src == DamageSource.WITHER;
            case "explosion": case "player_explosion": return src.isExplosion();
            case "arrow": return "arrow".equals(d);
            case "trident": return "trident".equals(d);
            case "thorns": return "thorns".equals(d);
            case "out_of_world": return src == DamageSource.OUT_OF_WORLD;
            case "fly_into_wall": return src == DamageSource.FLY_INTO_WALL;
            case "generic": return src == DamageSource.GENERIC;
            default: return t.equals(d);
        }
    }

    public static boolean isAny(DamageSource src, String... modernTypes) {
        for (String t : modernTypes) if (is(src, t)) return true;
        return false;
    }

    /**
     * MCreator "despawn + summon other entity here" (variant swaps): removes {@code old} and spawns {@code factory}'s
     * mob at its position and rotation with onInitialSpawn (MOB_SUMMONED finalizeSpawn). Returns the new mob.
     */
    public static <T extends net.minecraft.entity.EntityLiving> T replace(net.minecraft.entity.Entity old, java.util.function.Function<net.minecraft.world.World, T> factory) {
        old.setDead();
        T e = factory.apply(old.world);
        e.setLocationAndAngles(old.posX, old.posY, old.posZ, old.rotationYaw, old.rotationPitch);
        e.renderYawOffset = old.rotationYaw;
        e.rotationYawHead = old.rotationYaw;
        e.onInitialSpawn(old.world.getDifficultyForLocation(new net.minecraft.util.math.BlockPos(e)), null);
        old.world.spawnEntity(e);
        return e;
    }
}

package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.EntityLiving;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 1.19+ SpawnPlacements.register predicates (MCreator "natural spawning condition"): the predicate REPLACES the
 * vanilla rule (monster light level etc.), only collision is still checked. Spawners are left alone.
 * Also {@link #unique}: none of the given classes within {@code size} (MCreator NONE(X, size)).
 */
public final class ModernSpawns {
    public interface Rule { boolean test(World w, BlockPos pos, EntityLiving e); }

    private static final Map<Class<?>, Rule> RULES = new LinkedHashMap<>();
    private static boolean hooked;

    private ModernSpawns() {}

    public static synchronized void rule(Class<? extends EntityLiving> cls, Rule r) {
        RULES.put(cls, r);
        if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(new ModernSpawns.Hook()); }
    }

    @SafeVarargs
    public static boolean unique(World w, BlockPos p, double size, Class<? extends net.minecraft.entity.Entity>... classes) {
        for (Class<? extends net.minecraft.entity.Entity> c : classes)
            if (com.electrifiedded.archaiclib.modern.world.ModernWorld.any(w, c, p.getX() + 0.5, p.getY(), p.getZ() + 0.5, size)) return false;
        return true;
    }

    public static final class Hook {
        @SubscribeEvent
        public void check(LivingSpawnEvent.CheckSpawn e) {
            if (e.isSpawner() || !(e.getEntityLiving() instanceof EntityLiving)) return;
            Rule r = RULES.get(e.getEntityLiving().getClass());
            if (r == null) return;
            EntityLiving el = (EntityLiving) e.getEntityLiving();
            boolean ok = r.test(e.getWorld(), new BlockPos(e.getX(), e.getY(), e.getZ()), el) && el.isNotColliding();
            e.setResult(ok ? Event.Result.ALLOW : Event.Result.DENY);
        }
    }
}

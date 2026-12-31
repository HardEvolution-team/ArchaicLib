package com.electrifiedded.archaiclib.modern.weapon;

import java.util.*;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.*;

/** Ordered hits for beams and scatter weapons, clipped at solid terrain. */
public record CombatRay(Vec3d end, List<EntityLivingBase> hits) {
    public static CombatRay trace(EntityPlayer player, Vec3d direction, double range, int limit) {
        if (range <= 0 || range > 256 || limit < 1) throw new IllegalArgumentException();
        Vec3d origin = player.getPositionEyes(1);
        Vec3d end = origin.add(direction.normalize().scale(range));
        RayTraceResult wall = player.world.rayTraceBlocks(origin, end, false, true, false);
        if (wall != null) end = wall.hitVec;
        record Hit(EntityLivingBase target, Vec3d point) {}
        List<Hit> contacts = new ArrayList<>();
        for (EntityLivingBase e : player.world.getEntitiesWithinAABB(EntityLivingBase.class,
                Flight.box(origin, end).grow(1))) {
            if (e == player || !e.isEntityAlive() || !(e.canBeCollidedWith() || e instanceof HitShapes)
                    || e instanceof EntityPlayer other && other.isSpectator()) continue;
            AxisAlignedBB box = e.getEntityBoundingBox().grow(e.getCollisionBorderSize());
            RayTraceResult contact = box.calculateIntercept(origin, end);
            if (box.contains(origin)) contacts.add(new Hit(e, origin));
            else if (contact != null) contacts.add(new Hit(e, contact.hitVec));
        }
        contacts.sort(Comparator.comparingDouble(h -> h.point.squareDistanceTo(origin)));
        if (contacts.size() >= limit) end = contacts.get(limit - 1).point;
        return new CombatRay(end, contacts.stream().limit(limit).map(Hit::target).toList());
    }
}

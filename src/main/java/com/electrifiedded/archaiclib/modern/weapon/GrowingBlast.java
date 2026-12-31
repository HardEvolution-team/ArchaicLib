package com.electrifiedded.archaiclib.modern.weapon;

import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.entity.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/** An explosion that is a growing sphere: each living thing is touched once, when the sphere reaches it. */
public final class GrowingBlast {
    public final Vec3d center;
    public final double max,growth;
    public double radius;
    private final Set<Integer> touched=new HashSet<>();
    /** @param radius first radius @param growth blocks per second */
    public GrowingBlast(Vec3d center,double radius,double growth,double max) {
        this.center=center;this.radius=radius;this.growth=growth;this.max=max;
    }
    /** @param touch gets the victim and the radius at the moment of contact @return true when the sphere is spent */
    public boolean tick(World world,double seconds,BiConsumer<EntityLivingBase,Double> touch) {
        double before=radius;
        radius=Math.min(max,radius+growth*seconds);
        for(EntityLivingBase e:world.getEntitiesWithinAABB(EntityLivingBase.class,Flight.box(center,center).grow(radius))) {
            if(!e.isEntityAlive() || touched.contains(e.getEntityId()) || e instanceof EntityPlayer p && p.isSpectator())continue;
            AxisAlignedBB b=e.getEntityBoundingBox();
            Vec3d near=new Vec3d(MathHelper.clamp(center.x,b.minX,b.maxX),MathHelper.clamp(center.y,b.minY,b.maxY),MathHelper.clamp(center.z,b.minZ,b.maxZ));
            double distance=near.distanceTo(center);
            if(distance>radius || !Flight.visible(world,center,Flight.center(b)) && !Flight.visible(world,center,near))continue;
            touched.add(e.getEntityId());
            touch.accept(e,Math.max(before,distance));
        }
        return radius>=max;
    }
}

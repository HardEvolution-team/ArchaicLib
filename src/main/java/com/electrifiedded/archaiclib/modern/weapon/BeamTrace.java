package com.electrifiedded.archaiclib.modern.weapon;

import java.util.*;
import net.minecraft.entity.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;

/** Straight beam from any point: everything alive on it in order, with contact points, up to the first solid block. */
public record BeamTrace(Vec3d start,Vec3d end,EnumFacing side,List<Contact> contacts) {
    public record Contact(EntityLivingBase target,Vec3d point) {}
    public static BeamTrace of(Entity source,Vec3d start,Vec3d direction,double range,double radius) {
        Vec3d end=start.add(direction.normalize().scale(range));
        RayTraceResult wall=source.world.rayTraceBlocks(start,end,false,true,false);
        if(wall!=null)end=wall.hitVec;
        List<Contact> found=new ArrayList<>();
        for(EntityLivingBase e:source.world.getEntitiesWithinAABB(EntityLivingBase.class,Flight.box(start,end).grow(radius+1))) {
            if(e==source || !e.isEntityAlive() || !(e.canBeCollidedWith() || e instanceof HitShapes) || e instanceof EntityPlayer p && p.isSpectator())continue;
            AxisAlignedBB box=e.getEntityBoundingBox().grow(radius);
            RayTraceResult hit=box.contains(start)?null:box.calculateIntercept(start,end);
            if(hit!=null)found.add(new Contact(e,hit.hitVec));
            else if(box.contains(start))found.add(new Contact(e,start));
        }
        found.sort(Comparator.comparingDouble(c->c.point.squareDistanceTo(start)));
        return new BeamTrace(start,end,wall==null?null:wall.sideHit,found);
    }
    /** Direction after bouncing off a block face. */
    public static Vec3d reflect(Vec3d direction,EnumFacing side) {
        Vec3d n=new Vec3d(side.getDirectionVec());
        return direction.subtract(n.scale(2*n.dotProduct(direction)));
    }
    /** Aim assist of a ricochet: the first hostile with a clear line inside a thick beam, null when there is none. */
    public static Contact assist(EntityPlayer source,Vec3d start,Vec3d direction,double range,double radius) {
        Vec3d end=start.add(direction.normalize().scale(range));
        Contact best=null;double closest=Double.MAX_VALUE;
        for(EntityLivingBase e:Flight.contacts(source,start,end,radius)) {
            if(!(e instanceof net.minecraft.entity.monster.IMob) || source.isOnSameTeam(e))continue;
            Vec3d body=Flight.center(e);
            double d=body.squareDistanceTo(start);
            if(d<closest && body.subtract(start).dotProduct(direction)>0 && Flight.visible(source.world,start,body)) {closest=d;best=new Contact(e,body);}
        }
        return best;
    }
}

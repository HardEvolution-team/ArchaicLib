package com.electrifiedded.archaiclib.modern.weapon;

import java.util.*;
import net.minecraft.entity.*;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/** Short-lived server projectiles. Owner handles visuals and impact policy. */
public final class Flight {
    public Vec3d position, velocity;
    public int age;
    /** First living contact of the last sweep; null for terrain or a miss. */
    public EntityLivingBase victim;
    public Flight(Vec3d origin,Vec3d velocity) {
        position=origin;
        this.velocity=velocity;
    }

    /** Sweep a full tick, clipping entities to the first block. */
    public boolean step(World world,Entity shooter,double gravity,boolean hitLiving) {
        return step(world,shooter,gravity,hitLiving?.13:-1);
    }

    /** Negative padding disables living contacts. Block clipping always uses the centre line. */
    public boolean step(World world,Entity shooter,double gravity,double padding) {
        victim=null;
        age++;
        Vec3d next=position.add(velocity);
        RayTraceResult wall=world.rayTraceBlocks(position,next,false,true,false);
        if(wall!=null) next=wall.hitVec;
        boolean hit=wall!=null;
        if(padding>=0) {
            for(EntityLivingBase e:world.getEntitiesWithinAABB(EntityLivingBase.class,Flight.box(position,next).grow(Math.max(.5,padding)))) {
                if(e==shooter || !e.isEntityAlive() || !(e.canBeCollidedWith() || e instanceof HitShapes) || e instanceof EntityPlayer p && p.isSpectator()) continue;
                AxisAlignedBB box=e.getEntityBoundingBox().grow(padding);
                if(box.contains(position)) {victim=e;return true;}
                RayTraceResult collision=box.calculateIntercept(position,next);
                if(collision!=null) {next=collision.hitVec;hit=true;victim=e;}
            }
        }
        position=next;
        velocity=velocity.add(0,-gravity,0);
        return hit;
    }

    /** AxisAlignedBB.getCenter() exists on the client only in 1.12.2; this one is safe on a dedicated server. */
    public static Vec3d center(AxisAlignedBB b) {return new Vec3d((b.minX+b.maxX)*.5,(b.minY+b.maxY)*.5,(b.minZ+b.maxZ)*.5);}
    public static Vec3d center(Entity e) {return center(e.getEntityBoundingBox());}
    /** The two-vector constructor of AxisAlignedBB is client only as well. */
    public static AxisAlignedBB box(Vec3d a,Vec3d b) {return new AxisAlignedBB(a.x,a.y,a.z,b.x,b.y,b.z);}

    public boolean intersects(Vec3d start,Vec3d end,double radius) {
        AxisAlignedBB box=Flight.box(position,position).grow(radius);
        return box.contains(start) || box.calculateIntercept(start,end)!=null;
    }

    /** Piercing sweep for a moving hazard. Supply an already terrain-clipped segment. */
    public static List<EntityLivingBase> contacts(Entity source,Vec3d start,Vec3d end,double radius) {
        List<EntityLivingBase> hits=new ArrayList<>();
        for(EntityLivingBase e:source.world.getEntitiesWithinAABB(EntityLivingBase.class,Flight.box(start,end).grow(radius))) {
            if(e==source || !e.isEntityAlive() || !(e.canBeCollidedWith() || e instanceof HitShapes) || e instanceof EntityPlayer p && p.isSpectator()) continue;
            AxisAlignedBB box=e.getEntityBoundingBox().grow(radius);
            if(box.contains(start) || box.calculateIntercept(start,end)!=null) hits.add(e);
        }
        return hits;
    }

    public static boolean visible(World world,Vec3d a,Vec3d b) {
        return world.rayTraceBlocks(a,b,false,true,false)==null;
    }

    public static EntityLivingBase nearestHostile(EntityPlayer p,Vec3d origin,double range) {
        double closest=range*range;
        EntityLivingBase target=null;
        for(EntityLivingBase e:p.world.getEntitiesWithinAABB(EntityLivingBase.class,Flight.box(origin,origin).grow(range))) {
            if(!(e instanceof IMob) || !e.isEntityAlive() || p.isOnSameTeam(e)) continue;
            Vec3d aim=e.getPositionEyes(1);
            double distance=origin.squareDistanceTo(aim);
            if(distance<closest && visible(p.world,origin,aim)) { closest=distance;target=e; }
        }
        return target;
    }

    /** Redirect an incoming arrow or fireball within reach, preserving projectile-specific behaviour. */
    public static boolean reflect(EntityPlayer player,double reach) {
        Vec3d eye=player.getPositionEyes(1), look=player.getLookVec();
        List<Entity> shots=player.world.getEntitiesWithinAABBExcludingEntity(player,player.getEntityBoundingBox().grow(reach));
        shots.sort(Comparator.comparingDouble(e->e.getDistanceSq(player)));
        for(Entity shot:shots) {
            if(!(shot instanceof EntityArrow || shot instanceof EntityFireball) || shot.isDead) continue;
            Vec3d pos=shot.getPositionVector(), delta=pos.subtract(eye);
            Vec3d speed=new Vec3d(shot.motionX,shot.motionY,shot.motionZ);
            if(delta.lengthSquared()>reach*reach || look.dotProduct(delta)<0 || speed.dotProduct(delta)>=0 || !visible(player.world,eye,pos)) continue;
            if(shot instanceof EntityArrow arrow) {
                if(arrow.shootingEntity==player) continue;
                arrow.shootingEntity=player;
                arrow.shoot(look.x,look.y,look.z,3.2f,0);
                arrow.setIsCritical(true);
            } else if(shot instanceof EntityFireball ball) {
                if(ball.shootingEntity==player) continue;
                ball.shootingEntity=player;
                ball.motionX=look.x*1.6; ball.motionY=look.y*1.6; ball.motionZ=look.z*1.6;
                ball.accelerationX=look.x*.1; ball.accelerationY=look.y*.1; ball.accelerationZ=look.z*.1;
            }
            shot.velocityChanged=true;
            return true;
        }
        return false;
    }
}

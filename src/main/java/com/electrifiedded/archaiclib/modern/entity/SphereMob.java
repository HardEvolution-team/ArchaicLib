package com.electrifiedded.archaiclib.modern.entity;

import com.electrifiedded.archaiclib.modern.model.BakedSkin;
import com.electrifiedded.archaiclib.modern.weapon.*;
import java.util.*;
import net.minecraft.entity.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.datasync.*;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/**
 * A BakedChaser that is moved by its own code instead of vanilla tasks, chooses its clips itself and is hit on the
 * spheres of its bones. Subclasses do their thinking in updateAITasks and call play, face and walk.
 */
public abstract class SphereMob extends BakedChaser implements HitShapes,IEntityMultiPart {
    private static final DataParameter<Integer> CLIP=EntityDataManager.createKey(SphereMob.class,DataSerializers.VARINT);
    private final BoneSpheres.Parts parts;
    private int clipAge;

    protected SphereMob(World w) {super(w);parts=new BoneSpheres.Parts(this,spheres().count());}

    protected abstract BoneSpheres spheres();
    /** Radii for this gun, or null for those of the spheres. */
    protected float[] radii(GunSpec gun) {return null;}
    protected boolean shows(int sphere) {return true;}
    /** A sword, an arrow or the like met a sphere. */
    protected abstract boolean struck(int sphere,DamageSource source,float amount);

    @Override protected void entityInit() {super.entityInit();dataManager.register(CLIP,0);}
    @Override protected void initEntityAI() {}
    @Override public void notifyDataManagerChange(DataParameter<?> key) {
        super.notifyDataManagerChange(key);
        if(CLIP.equals(key))clipAge=0;
    }

    /** @param rate frames of the clip for 1/60 second; @param from its first frame; @param loop or stay on the last one */
    protected void play(int clip,float rate,int from,boolean loop) {
        int seq=(dataManager.get(CLIP)>>5)+1&7;
        dataManager.set(CLIP,clip | (loop?16:0) | seq<<5 | MathHelper.clamp(Math.round(rate*20),0,255)<<8 | Math.max(0,from)<<16);
    }
    /** Starts a loop, or only changes its speed when it already runs. */
    protected void cycle(int clip,float rate) {
        int now=dataManager.get(CLIP);
        boolean same=(now&31)==(clip|16);
        if(same && Math.abs((now>>8&255)/20f-rate)<.12f)return;
        play(clip,rate,same?clipFrame(0):0,true);
    }
    public int clip() {return dataManager.get(CLIP)&15;}
    /** Frame inside the clip. */
    public int clipFrame(float partial) {
        int v=dataManager.get(CLIP),length=BakedSkin.get(model()).length(v&15);
        int at=(v>>>16)+(int)((clipAge+partial)*3*((v>>8&255)/20f));
        return (v&16)!=0?at%length:Math.min(at,length-1);
    }
    protected boolean clipDone() {return clipFrame(0)>=BakedSkin.get(model()).length(clip())-1;}
    @Override public int frame(float partial) {return BakedSkin.get(model()).start(clip())+clipFrame(partial);}

    @Override protected float updateDistance(float yaw,float moved) {
        renderYawOffset=rotationYaw;
        return moved;
    }
    /** @param heading radians, 0 looks to +z and a quarter turn to +x */
    protected void face(double heading) {rotationYaw=rotationYawHead=renderYawOffset=(float)Math.toDegrees(-heading);}
    protected double heading() {return Math.toRadians(-rotationYaw);}
    /** The turn from the heading to a place, -pi to pi. */
    protected double turnTo(double x,double z) {
        double d=Math.atan2(x-posX,z-posZ)-heading();
        return Math.atan2(Math.sin(d),Math.cos(d));
    }
    protected void walk(double speed) {
        double a=heading();
        motionX=Math.sin(a)*speed;motionZ=Math.cos(a)*speed;
    }

    /** World position of a point on a bone. */
    public Vec3d bonePoint(int bone,float x,float y,float z) {
        return BoneSpheres.point(BakedSkin.get(model()),frame(0),bone,x,y,z,getPositionVector(),renderYawOffset,modelScale());
    }
    public Vec3d sphere(int i) {return spheres().center(i,BakedSkin.get(model()),frame(0),getPositionVector(),renderYawOffset,modelScale());}
    public double sphereRadius(int i) {return spheres().radius(i)*modelScale();}

    @Override public Strike strike(Vec3d from,Vec3d to,GunSpec gun) {
        float[] own=radii(gun);
        Strike best=null;
        Vec3d dir=to.subtract(from);
        double near=dir.length();
        dir=dir.normalize();
        for(int i=0;i<spheres().count();i++) {
            if(!shows(i))continue;
            Vec3d c=sphere(i);
            double d=BoneSpheres.ray(from,dir,c,own==null?sphereRadius(i):own[i]*modelScale());
            if(d>=0 && d<near) {near=d;best=new Strike(from.add(dir.scale(d)),c,i);}
        }
        return best;
    }
    /** The sphere that this body stands in most deeply, or -1. */
    protected int touching(Entity e,double grow) {
        AxisAlignedBB b=e.getEntityBoundingBox();
        int best=-1;
        double deep=0;
        for(int i=0;i<spheres().count();i++) {
            Vec3d c=sphere(i);
            double x=c.x-MathHelper.clamp(c.x,b.minX,b.maxX),y=c.y-MathHelper.clamp(c.y,b.minY,b.maxY),z=c.z-MathHelper.clamp(c.z,b.minZ,b.maxZ);
            double in=sphereRadius(i)*grow-Math.sqrt(x*x+y*y+z*z);
            if(in>deep) {deep=in;best=i;}
        }
        return best;
    }

    @Override public Entity[] getParts() {return parts.array;}
    @Override public World getWorld() {return world;}
    @Override public boolean canBeCollidedWith() {return false;}
    @Override public boolean canBePushed() {return false;}
    @Override protected void collideWithNearbyEntities() {}
    @Override public boolean attackEntityFromPart(MultiPartEntityPart part,DamageSource source,float amount) {
        return !world.isRemote && struck(BoneSpheres.Parts.index(part),source,amount);
    }
    @Override public void onUpdate() {
        super.onUpdate();
        clipAge++;
        for(int i=0;i<parts.array.length;i++)parts.place(i,sphere(i),shows(i)?sphereRadius(i):.01);
    }

    protected static boolean fair(EntityPlayer p) {return p.isEntityAlive() && !p.isSpectator() && !p.capabilities.disableDamage;}
    protected List<EntityPlayer> players(double range) {
        return world.getEntitiesWithinAABB(EntityPlayer.class,getEntityBoundingBox().grow(range),p->fair(p) && getDistanceSq(p)<range*range);
    }
    protected EntityPlayer nearest(double range) {
        EntityPlayer best=null;
        for(EntityPlayer p:players(range))if(best==null || getDistanceSq(p)<getDistanceSq(best))best=p;
        return best;
    }

    /** Damage without the pause and the knock back of Minecraft, for attacks that bite many times a second; and a push. */
    public static boolean wound(EntityLivingBase victim,DamageSource source,float amount,Vec3d push) {
        if(victim instanceof EntityPlayer p && !fair(p))return false;
        double x=victim.motionX,y=victim.motionY,z=victim.motionZ;
        victim.hurtResistantTime=0;
        boolean hit=victim.attackEntityFrom(source,amount);
        victim.motionX=x;victim.motionY=y;victim.motionZ=z;
        if(victim instanceof EntityPlayer)victim.velocityChanged=false;
        if(push!=null)FxNet.push(victim,push);
        return hit;
    }
}

package com.electrifiedded.archaiclib.modern.weapon;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;

/**
 * The flying round of a launcher: straight, with a smoke trail, explodes on the first thing it meets. A mod using it
 * registers this class with its EntityRegistry and renders it with RenderBakedRocket.
 */
public class EntityRocket extends EntityThrowable implements IEntityAdditionalSpawnData {
    private float power=4;
    /** BakedSkin whose nose is +x, its texture and blocks for one unit of it. */
    public ResourceLocation model,texture;
    public float scale=0.04f;

    public EntityRocket(World w) {super(w);setSize(0.25f,0.25f);}
    public EntityRocket(World w,EntityLivingBase thrower,GunSpec g) {
        super(w,thrower);
        setSize(0.25f,0.25f);
        power=g.explosion;model=g.rocket;texture=g.rocketTexture;scale=g.rocketScale;
    }

    @Override protected float getGravityVelocity() {return 0;}

    @Override public void onUpdate() {
        super.onUpdate();
        if(world.isRemote) {
            // nothing on the first ticks: a trail that starts at the eye hides the whole view
            if(ticksExisted>2)for(int n=0;n<2;n++) {
                double f=n/2.0;
                world.spawnParticle(EnumParticleTypes.CLOUD,true,posX-motionX*f,posY-motionY*f,posZ-motionZ*f,0,0,0);
            }
            if(ticksExisted>1)world.spawnParticle(EnumParticleTypes.FLAME,true,posX-motionX*0.2,posY-motionY*0.2,posZ-motionZ*0.2,0,0,0);
        } else if(ticksExisted>100)explode(posX,posY,posZ);
    }

    @Override protected void onImpact(RayTraceResult hit) {
        if(world.isRemote || hit.entityHit!=null && hit.entityHit==getThrower())return;
        explode(hit.hitVec.x,hit.hitVec.y,hit.hitVec.z);
    }
    private void explode(double x,double y,double z) {
        if(isDead)return;
        world.createExplosion(getThrower(),x,y,z,power,false);
        setDead();
    }

    @Override public void writeEntityToNBT(NBTTagCompound t) {super.writeEntityToNBT(t);t.setFloat("power",power);}
    @Override public void readEntityFromNBT(NBTTagCompound t) {
        super.readEntityFromNBT(t);
        power=t.getFloat("power");
        setDead(); // its look is not saved: a rocket does not outlive the chunk
    }
    @Override public void writeSpawnData(ByteBuf b) {
        ByteBufUtils.writeUTF8String(b,model==null?"":model.toString());
        ByteBufUtils.writeUTF8String(b,texture==null?"":texture.toString());
        b.writeFloat(scale);
    }
    @Override public void readSpawnData(ByteBuf b) {
        String m=ByteBufUtils.readUTF8String(b),t=ByteBufUtils.readUTF8String(b);
        if(!m.isEmpty())model=new ResourceLocation(m);
        if(!t.isEmpty())texture=new ResourceLocation(t);
        scale=b.readFloat();
    }
}

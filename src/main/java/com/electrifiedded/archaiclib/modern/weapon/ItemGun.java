package com.electrifiedded.archaiclib.modern.weapon;

import java.util.*;
import net.minecraft.entity.*;
import net.minecraft.entity.player.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraft.util.text.TextComponentString;

/** A gun that shoots a ray: left button fires, the reload key loads. Ammunition lives in the stack. */
public class ItemGun extends Item {
    public final GunSpec spec;

    public ItemGun(ResourceLocation name,GunSpec spec) {
        this.spec=spec;
        setRegistryName(name);
        setTranslationKey(name.getNamespace()+"."+name.getPath());
        setMaxStackSize(1);
    }

    public NBTTagCompound tag(ItemStack s) {
        NBTTagCompound t=s.getTagCompound();
        if(t==null) {
            s.setTagCompound(t=new NBTTagCompound());
            t.setInteger("mag",spec.magazine);t.setInteger("ammo",spec.reserve);
        }
        return t;
    }
    public int magazine(ItemStack s) {return s.hasTagCompound()?s.getTagCompound().getInteger("mag"):spec.magazine;}
    public int reserve(ItemStack s) {return s.hasTagCompound()?s.getTagCompound().getInteger("ammo"):spec.reserve;}

    @Override public boolean shouldCauseReequipAnimation(ItemStack a,ItemStack b,boolean slot) {return slot || a.getItem()!=b.getItem();}
    @Override public boolean onBlockStartBreak(ItemStack s,BlockPos p,EntityPlayer player) {return true;}
    @Override public boolean onLeftClickEntity(ItemStack s,EntityPlayer player,Entity e) {return true;}
    @Override public boolean onEntitySwing(EntityLivingBase e,ItemStack s) {return true;}

    /** Server side. */
    void fire(EntityPlayerMP p,ItemStack s) {
        NBTTagCompound t=tag(s);
        long now=p.world.getTotalWorldTime()*3; // in frames: 3 per tick
        if(now+2<t.getLong("next"))return;
        if(spec.insert>0 && t.hasKey("insertAt")) {
            if(magazine(s)<=0)return;
            cancelInsert(t);
        }
        if(now<t.getLong("loaded")*3)return;
        t.setLong("next",Math.max(now,t.getLong("next"))+spec.delay);
        if(t.getInteger("mag")<=0) {
            play(p,spec.empty);
            reload(p,s);
            return;
        }
        if(!p.capabilities.isCreativeMode)t.setInteger("mag",t.getInteger("mag")-1);
        play(p,spec.fire);
        for(int i=0;i<spec.pellets;i++)shoot(p);
    }

    void reload(EntityPlayerMP p,ItemStack s) {
        NBTTagCompound t=tag(s);
        long time=p.world.getTotalWorldTime();
        int mag=t.getInteger("mag"),take=Math.min(spec.magazine-mag,t.getInteger("ammo"));
        if(time<t.getLong("loaded") || take<=0 || t.hasKey("insertAt"))return;
        if(spec.insert>0) {
            t.setLong("insertAt",time*3+spec.reload+spec.insert);
            t.setLong("loaded",time+(spec.reload+take*spec.insert+2)/3);
            return;
        }
        t.setInteger("mag",mag+take);t.setInteger("ammo",t.getInteger("ammo")-take);
        t.setLong("loaded",time+spec.reload/3);
        play(p,spec.cock);
    }

    private static void cancelInsert(NBTTagCompound t) {
        t.removeTag("insertAt");
        t.removeTag("loaded");
    }

    @Override public void onUpdate(ItemStack s,World world,Entity holder,int slot,boolean selected) {
        if(world.isRemote || spec.insert<=0 || !s.hasTagCompound())return;
        NBTTagCompound t=s.getTagCompound();
        if(!t.hasKey("insertAt"))return;
        if(!(holder instanceof EntityPlayerMP p) || p.getHeldItemMainhand()!=s || !p.isEntityAlive()
                || p.isSpectator() || magazine(s)>=spec.magazine || reserve(s)<=0) {
            cancelInsert(t);
            return;
        }
        long due=t.getLong("insertAt"),now=world.getTotalWorldTime()*3;
        if(now<due)return;
        // A dropped or stored stack must not catch up on missed rounds.
        if(now-due>=spec.insert) {cancelInsert(t);return;}
        t.setInteger("mag",magazine(s)+1);
        t.setInteger("ammo",reserve(s)-1);
        play(p,spec.cock);
        if(magazine(s)>=spec.magazine || reserve(s)==0)cancelInsert(t);
        else t.setLong("insertAt",due+spec.insert);
    }

    private static void play(EntityPlayer p,SoundEvent s) {
        if(s!=null)p.world.playSound(null,p.posX,p.posY,p.posZ,s,SoundCategory.PLAYERS,1,1);
    }

    private void shoot(EntityPlayerMP p) {
        Random r=p.getRNG();
        Vec3d from=p.getPositionEyes(1);
        Vec3d dir=p.getLook(1).add(r.nextGaussian()*spec.spread,r.nextGaussian()*spec.spread,r.nextGaussian()*spec.spread).normalize();
        if(spec.launch!=null) {spec.launch.launch(p,dir,spec);return;}
        if(spec.rocket!=null) {
            EntityRocket rocket=new EntityRocket(p.world,p,spec);
            rocket.shoot(dir.x,dir.y,dir.z,spec.rocketSpeed,0);
            p.world.spawnEntity(rocket);
            return;
        }
        Vec3d to=from.add(dir.scale(96));
        RayTraceResult wall=p.world.rayTraceBlocks(from,to,false,true,false);
        if(wall!=null)to=wall.hitVec;
        Entity best=null;HitShapes.Strike shape=null;Vec3d at=to;double near=from.squareDistanceTo(to);
        for(Entity e:p.world.getEntitiesWithinAABBExcludingEntity(p,p.getEntityBoundingBox().expand(to.x-from.x,to.y-from.y,to.z-from.z).grow(8))) {
            if(e instanceof HitShapes body) {
                // its own shapes, wherever they are around the box
                HitShapes.Strike s=body.strike(from,to,spec);
                if(s!=null && from.squareDistanceTo(s.at())<near) {near=from.squareDistanceTo(s.at());best=e;shape=s;at=s.at();}
                continue;
            }
            if(!e.canBeCollidedWith() || e instanceof MultiPartEntityPart part && part.parent instanceof HitShapes)continue;
            RayTraceResult hit=e.getEntityBoundingBox().grow(0.1).calculateIntercept(from,to);
            if(hit!=null && from.squareDistanceTo(hit.hitVec)<near) {near=from.squareDistanceTo(hit.hitVec);best=e;shape=null;at=hit.hitVec;}
        }
        if(spec.explosion>0) {p.world.createExplosion(p,at.x,at.y,at.z,spec.explosion,false);return;}
        if(best!=null) {
            best.hurtResistantTime=0;
            if(shape!=null)((HitShapes)best).shot(p,from,shape,spec);
            else if(best instanceof ShotTarget)((ShotTarget)best).shot(p,at,spec.damage);
            else best.attackEntityFrom(DamageSource.causePlayerDamage(p),spec.damage);
        } else if(wall!=null && spec.wall!=null) {
            spec.wall.hit(p,wall,spec);
        } else if(wall!=null) {
            p.getServerWorld().spawnParticle(EnumParticleTypes.SMOKE_NORMAL,at.x,at.y,at.z,3,0.02,0.02,0.02,0.01);
        }
    }
}

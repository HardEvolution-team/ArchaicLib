package com.electrifiedded.archaiclib.modern.entity;

import com.electrifiedded.archaiclib.modern.model.BakedSkin;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.*;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.datasync.*;
import net.minecraft.util.*;
import net.minecraft.world.World;

/** A monster that runs at players and is drawn from a BakedSkin: clips for standing, running, attacking and dying. */
public abstract class BakedChaser extends EntityMob {
    private static final DataParameter<Integer> DEATH=EntityDataManager.createKey(BakedChaser.class,DataSerializers.VARINT);
    private int attackStart=-1000;

    protected BakedChaser(World w) {super(w);}

    public abstract ResourceLocation model();
    public abstract ResourceLocation texture();
    /** Blocks for one unit of the model. */
    public abstract float modelScale();
    protected abstract int idleClip();
    protected abstract int runClip();
    protected abstract int attackClip();
    protected abstract int[] deathClips();

    @Override protected void entityInit() {super.entityInit();dataManager.register(DEATH,0);}
    @Override protected void initEntityAI() {
        tasks.addTask(0,new EntityAISwimming(this));
        tasks.addTask(2,new EntityAIAttackMelee(this,1.0,false));
        tasks.addTask(6,new EntityAIWanderAvoidWater(this,0.5));
        tasks.addTask(7,new EntityAIWatchClosest(this,EntityPlayer.class,8));
        targetTasks.addTask(1,new EntityAIHurtByTarget(this,false));
        targetTasks.addTask(2,new EntityAINearestAttackableTarget<>(this,EntityPlayer.class,false));
    }

    @Override public boolean attackEntityAsMob(Entity e) {
        world.setEntityState(this,(byte)4);
        return super.attackEntityAsMob(e);
    }
    @Override public void handleStatusUpdate(byte id) {
        if(id==4)attackStart=ticksExisted; else super.handleStatusUpdate(id);
    }

    private int death() {return deathClips()[Math.min(dataManager.get(DEATH),deathClips().length-1)];}
    @Override public void onDeath(DamageSource s) {
        if(!world.isRemote)dataManager.set(DEATH,rand.nextInt(deathClips().length));
        super.onDeath(s);
    }
    /** Stays for its whole death clip. */
    @Override protected void onDeathUpdate() {
        if(++deathTime>=BakedSkin.get(model()).length(death())/2+40 && !world.isRemote)setDead();
    }

    /** Frame of the baked animation to draw now; the game plays 60 frames a second. */
    public int frame(float partial) {
        BakedSkin m=BakedSkin.get(model());
        if(deathTime>0) {
            int c=death();
            return m.start(c)+Math.min((int)((deathTime+partial-1)*3),m.length(c)-1);
        }
        float attack=(ticksExisted-attackStart+partial)*2;
        if(attack>=0 && attack<m.length(attackClip()))return m.start(attackClip())+(int)attack;
        boolean run=prevLimbSwingAmount>0.05f;
        int c=run?runClip():idleClip();
        float at=run?(limbSwing-limbSwingAmount*(1-partial))*18:(ticksExisted+partial)*2+getEntityId()*7;
        return m.start(c)+Math.floorMod((int)at,m.length(c));
    }
}

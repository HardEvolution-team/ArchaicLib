package com.electrifiedded.archaiclib.modern.entity;

import com.electrifiedded.archaiclib.modern.geo.GeoAnimator;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.network.datasync.EntityDataManager;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import java.util.HashSet;
import java.util.Set;

/**
 * Base for ported MCreator/GeckoLib monsters: synced one-shot animation trigger (MCreator setAnimation /
 * animationprocedure), synced texture variant (MCreator TEXTURE data), damage-type immunities by 1.20 key.
 * Use {@link #oneShot(GeoAnimator.Controller)} as the "procedure" controller of the renderer's GeoAnimator.
 */
public abstract class EntityGeoMob extends EntityMob {
    private static final DataParameter<String> ANIM = EntityDataManager.createKey(EntityGeoMob.class, DataSerializers.STRING);
    private static final DataParameter<String> TEXTURE = EntityDataManager.createKey(EntityGeoMob.class, DataSerializers.STRING);
    private static final DataParameter<Boolean> GEO_AGGRESSIVE = EntityDataManager.createKey(EntityGeoMob.class, DataSerializers.BOOLEAN);
    private static final DataParameter<String> STATE_ANIM = EntityDataManager.createKey(EntityGeoMob.class, DataSerializers.STRING);
    private final Set<String> immune = new HashSet<>();
    private int animSeq;
    // client
    private String oneShot;
    private boolean oneShotNew;

    protected EntityGeoMob(World w) { super(w); }

    @Override
    protected void entityInit() {
        super.entityInit();
        dataManager.register(ANIM, "");
        dataManager.register(TEXTURE, defaultTexture());
        dataManager.register(GEO_AGGRESSIVE, false);
        dataManager.register(STATE_ANIM, "");
    }

    /** 1.19 Mob.isAggressive(): has an attack target; synced so client animation predicates can use it */
    public boolean isAggressive() { return dataManager.get(GEO_AGGRESSIVE); }

    @Override
    public void onLivingUpdate() {
        super.onLivingUpdate();
        if (!world.isRemote) {
            boolean a = getAttackTarget() != null;
            if (a != dataManager.get(GEO_AGGRESSIVE)) dataManager.set(GEO_AGGRESSIVE, a);
        }
    }

    protected String defaultTexture() { return ""; }

    public String getTexture() { return dataManager.get(TEXTURE); }
    public void setTexture(String t) { dataManager.set(TEXTURE, t); }

    /** server: play an animation once on all clients (same name twice restarts it) */
    public void playAnimation(String name) {
        if (world.isRemote) { oneShot = name; oneShotNew = true; return; }
        dataManager.set(ANIM, name + "#" + (++animSeq));
    }

    @Override
    public void notifyDataManagerChange(DataParameter<?> key) {
        super.notifyDataManagerChange(key);
        if (world.isRemote && ANIM.equals(key)) {
            String v = dataManager.get(ANIM);
            int h = v.lastIndexOf('#');
            if (!v.isEmpty()) { oneShot = h < 0 ? v : v.substring(0, h); oneShotNew = true; }
        }
    }

    /** controller predicate for one-shot animations */
    public GeoAnimator.Request oneShot(GeoAnimator.Controller c) {
        if (oneShotNew) { oneShotNew = false; c.forceReset(); return GeoAnimator.Request.play(oneShot); }
        if (oneShot == null) return null;
        if (c.finished()) { oneShot = null; return null; }
        return GeoAnimator.Request.play(oneShot);
    }

    public boolean isPlayingOneShot() { return oneShot != null; }

    /**
     * MCreator setAnimation(name) / animationprocedure as a state: the clip keeps playing (looping or holding its
     * last frame per the json) until set to "" or "empty". Setting the same name again does not restart it.
     */
    public void setStateAnimation(String name) {
        String v = name == null || name.equals("empty") ? "" : name;
        if (!v.equals(dataManager.get(STATE_ANIM))) dataManager.set(STATE_ANIM, v);
    }

    public String getStateAnimation() { return dataManager.get(STATE_ANIM); }

    public boolean hasStateAnimation() { return !dataManager.get(STATE_ANIM).isEmpty(); }

    /** controller predicate for {@link #setStateAnimation}; one-shots ({@link #playAnimation}) win */
    public GeoAnimator.Request stateAnim(GeoAnimator.Controller c) {
        GeoAnimator.Request r = oneShot(c);
        if (r != null) return r;
        String s = dataManager.get(STATE_ANIM);
        return s.isEmpty() ? null : GeoAnimator.Request.play(s);
    }

    /** 1.20 DamageTypes keys this mob ignores ("fall", "in_fire", "drown"...) */
    protected void immuneTo(String... types) { for (String t : types) immune.add(t); }

    @Override
    public boolean attackEntityFrom(DamageSource src, float amount) {
        for (String t : immune) if (ModernMobs.is(src, t)) return false;
        return super.attackEntityFrom(src, amount);
    }

    @Override
    public void writeEntityToNBT(NBTTagCompound nbt) {
        super.writeEntityToNBT(nbt);
        nbt.setString("Texture", getTexture());
    }

    @Override
    public void readEntityFromNBT(NBTTagCompound nbt) {
        super.readEntityFromNBT(nbt);
        if (nbt.hasKey("Texture")) setTexture(nbt.getString("Texture"));
    }
}

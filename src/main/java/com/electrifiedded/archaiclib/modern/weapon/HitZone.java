package com.electrifiedded.archaiclib.modern.weapon;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.math.Vec3d;

/** Rough body part of any mob from the contact point: head around the eyes, limbs in the lower part of upright ones. */
public enum HitZone {
    HEAD,BODY,LIMB;
    public static HitZone of(EntityLivingBase e,Vec3d at) {
        double y=at.y-e.posY,eye=e.getEyeHeight(),h=e.height;
        if(y>=eye-Math.min(.32,h*.18))return HEAD;
        return h>e.width*1.6 && y<h*.38?LIMB:BODY;
    }
}

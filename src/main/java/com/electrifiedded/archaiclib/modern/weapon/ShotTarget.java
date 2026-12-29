package com.electrifiedded.archaiclib.modern.weapon;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.Vec3d;

/** An entity that wants to know where a bullet of a fire arm struck it (weak points, armour plates). */
public interface ShotTarget {
    /** Server side, in place of attackEntityFrom. @param at the point of the hit box that the bullet entered */
    void shot(EntityPlayer by,Vec3d at,float damage);
}

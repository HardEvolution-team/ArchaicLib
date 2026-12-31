package com.electrifiedded.archaiclib.modern.weapon;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.Vec3d;

/** An entity whose body is not its bounding box: bullets are tested against its own shapes, such as BoneSpheres. */
public interface HitShapes {
    /** @param at where the bullet enters; @param center of the shape; @param part its number */
    record Strike(Vec3d at,Vec3d center,int part) {}
    /** The nearest shape on the way, or null; the dead are asked too. @param gun may be null */
    Strike strike(Vec3d from,Vec3d to,GunSpec gun);
    /** Server side: a bullet of the player struck. */
    void shot(EntityPlayer by,Vec3d from,Strike hit,GunSpec gun);
}

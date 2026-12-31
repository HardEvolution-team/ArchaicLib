package com.electrifiedded.archaiclib.modern.weapon;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;

/** One fire arm of a ported game. Fire delay and reload are in frames of a 60 Hz game. */
public final class GunSpec {
    public int magazine=10,reserve=100,delay=8,reload=90,pellets=1;
    /** With a positive insert interval, reload is the lead-in before individual rounds (60 Hz). */
    public int insert;
    public float damage=5,spread=0.01f,kick=3,explosion;
    public boolean automatic;
    public SoundEvent fire,cock,empty;
    /** BakedSkin meshes: the body and the part that goes back with each shot (may be null). */
    public ResourceLocation model,moving,texture;
    /** Way of the moving part, in model units, negative: backwards along x. */
    public float slide=-1.5f;

    /** Spent casing thrown out on each shot; null: none. */
    public ResourceLocation shell,shellTexture;
    public SoundEvent shellSound;
    /** Blocks for one unit of the casing model. */
    public float shellScale=0.02f;
    /** Ticks between the shot and the casing, such as for a pump. */
    public int shellDelay;
    /** The casings stay in a cylinder and all fall out on reload. */
    public boolean revolver;

    /** A flying round (EntityRocket) in place of the ray, when not null. */
    public ResourceLocation rocket,rocketTexture;
    public float rocketScale=0.04f,rocketSpeed=1.6f;

    /** What a bullet does to a wall in place of the puff of smoke; and the round of a launcher in place of EntityRocket. Server side. */
    public interface WallHit {void hit(net.minecraft.entity.player.EntityPlayerMP by,net.minecraft.util.math.RayTraceResult wall,GunSpec gun);}
    public interface Launch {void launch(net.minecraft.entity.player.EntityPlayerMP by,net.minecraft.util.math.Vec3d dir,GunSpec gun);}
    /** A number of the mod for this gun, such as the slot it has in the original game. */
    public int slot=-1;
    public WallHit wall;
    public Launch launch;
}

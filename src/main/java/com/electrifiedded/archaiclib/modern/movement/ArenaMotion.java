package com.electrifiedded.archaiclib.modern.movement;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.Vec3d;

/** One local controller per player. Speeds are blocks/tick. */
public final class ArenaMotion {
    public record Tuning(double run, double slide, double dash, double jump, int wallJumps,
                         int charges, int recoveryTicks, int dashTicks) {}
    private final Tuning tuning;
    private int energy, walls, burst;
    private boolean jumpHeld, slideHeld, slamming;
    private boolean boosted,impact;
    private int slamTicks,landingWindow;
    public boolean sliding() {return slideHeld && !slamming && burst==0;}
    public boolean slamming() {return slamming;}
    public boolean landedSlam() {return impact;}
    private Vec3d heading = Vec3d.ZERO;

    public ArenaMotion(Tuning tuning) {
        this.tuning = tuning;
        energy = tuning.charges * tuning.recoveryTicks;
    }
    public float charges() { return (float) energy / tuning.recoveryTicks; }
    public boolean dashing() { return burst > 0; }

    public void tick(EntityPlayer p, float forward, float left, boolean jump, boolean slide, boolean dash) {
        boolean rising = jump && !jumpHeld;
        boolean drop = slide && !slideHeld;
        jumpHeld = jump;
        slideHeld = slide;
        impact=p.onGround && slamming;
        if(impact)landingWindow=5;
        else if(landingWindow>0)landingWindow--;
        if (p.onGround) { walls = 0; slamming = false; boosted=false; }
        double yaw = Math.toRadians(p.rotationYaw);
        Vec3d look = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3d wish = look.scale(forward).add(Math.cos(yaw)*left, 0, Math.sin(yaw)*left).normalize();
        if (dash && energy >= tuning.recoveryTicks) {
            heading = wish.lengthSquared() > 0 ? wish : look;
            energy -= tuning.recoveryTicks;
            burst = tuning.dashTicks;
            slamming = false;boosted=false;landingWindow=0;
        } else if (!slide && burst == 0) energy = Math.min(energy+1, tuning.charges*tuning.recoveryTicks);
        if(rising && p.onGround && burst>0 && energy>=tuning.recoveryTicks) {
            energy-=tuning.recoveryTicks;burst=0;boosted=true;
            p.motionY=tuning.jump;horizontal(p,heading.scale(tuning.dash*.86));
        } else if (burst > 0) {
            burst--;
            p.motionY = 0;
            horizontal(p, heading.scale(tuning.dash));
        } else if (!p.onGround && (drop || slamming)) {
            if(!slamming)slamTicks=0;
            slamming = true;slamTicks++;boosted=false;
            p.motionY = -1.6;
            horizontal(p,Vec3d.ZERO);
        } else if(rising && landingWindow>0) {
            landingWindow=0;boosted=true;
            p.motionY=tuning.jump*(slide?1:1.55+Math.min(.8,slamTicks*.05));
            if(slide)horizontal(p,(wish.lengthSquared()>0?wish:look).scale(tuning.dash));
        } else if (rising && !p.onGround && p.collidedHorizontally && walls < tuning.wallJumps) {
            walls++;
            p.motionY = tuning.jump;
            horizontal(p, (wish.lengthSquared() > 0 ? wish : look).scale(-tuning.run));
        } else if (slide && p.onGround) {
            if (drop || heading.lengthSquared() == 0) heading = wish.lengthSquared() > 0 ? wish : look;
            if(rising) {p.motionY=tuning.jump;boosted=true;}
            horizontal(p, heading.scale(tuning.slide));
        } else if (wish.lengthSquared() > 0) {
            double blend = p.onGround ? 1 : boosted?.08:.16;
            double speed=boosted?Math.max(tuning.run,Math.hypot(p.motionX,p.motionZ)):tuning.run;
            horizontal(p, new Vec3d(p.motionX,0,p.motionZ).scale(1-blend).add(wish.scale(speed*blend)));
        }
    }
    private static void horizontal(EntityPlayer p, Vec3d v) { p.motionX = v.x; p.motionZ = v.z; }
}

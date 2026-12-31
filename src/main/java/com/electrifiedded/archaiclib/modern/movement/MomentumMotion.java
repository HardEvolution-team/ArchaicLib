package com.electrifiedded.archaiclib.modern.movement;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.*;

/**
 * Rigid body player controller of a fast shooter, stepped at a fixed rate that does not depend on the game tick:
 * ground lerp, air strafing, dash, slide, ground slam, wall jumps, wall cling and slide-storage jumps.
 * All speeds are in source units per second, {@link Tuning#scale} turns them into blocks.
 * Client side, one per local player. Call {@link #begin} before the vanilla movement of the tick and {@link #finish} after it:
 * the vanilla move is only used to resolve collisions.
 */
public final class MomentumMotion {
    /** @param scale blocks per unit @param step seconds @param walk,airAccel,jump,wallJump rigid body forces @param mass body mass */
    public record Tuning(double scale,double step,double gravity,double mass,double walk,double airAccel,double jump,double wallJump) {}
    public enum Signal {JUMP,WALLJUMP,LASTWALL,DASH,DASHJUMP,SLIDE,SLIDEEND,SLAM,SLAMEND,LAND,IMPACT,SHOCKWAVE,EXHAUSTED}
    public interface Listener {void on(Signal signal,double strength);}
    /** Directions are -1..1, x to the right. Times are System.nanoTime() of the key events. */
    public record Input(double right,double forward,boolean jump,boolean jumpHeld,boolean slide,boolean slideHeld,boolean slideReleased,
                        boolean dash,long jumpAt,long releaseAt) {}

    private static final int SLIDE_FRAMES=4;
    private final Tuning tuning;
    private final Listener listener;
    private final double run,dashSpeed,slideSpeed;
    private double vx,vy,vz,inX,inZ,lookX,lookZ,dodgeX,dodgeZ,storedX,storedZ,preX,preY,preZ;
    private double wind=-1,boostLeft,stamina=300,slam,preSlide,preSlideDelay,slideSafety,fallTime,cling,storage;
    private double jumpCooldown,jumping,slamCooldown,bounce,superJump,extraJump,sinceGround=9,sinceJump=9,fallSpeed,remainder;
    private int walls,framesSinceSlide=99;
    private long jumpAt,releaseAt;
    private boolean ground,falling,boost,sliding,heavy,fromGround,ending,holding,wall,invulnerable;
    private double wallX,wallZ;
    private double startX,startY,startZ,wantX,wantY,wantZ;
    private boolean begun;
    /** Stamina recovery multiplier. */
    public double recovery=1;

    public MomentumMotion(Tuning tuning,Listener listener) {
        this.tuning=tuning;this.listener=listener;
        run=tuning.walk*tuning.step*2.75;dashSpeed=run*3;slideSpeed=tuning.walk*tuning.step*4;
    }
    public double stamina() {return stamina;}
    public void refill() {stamina=300;}
    public boolean sliding() {return sliding;}
    public boolean slamming() {return heavy;}
    public boolean grounded() {return ground;}
    public boolean dashing() {return boost && !sliding;}
    public boolean invulnerable() {return invulnerable;}
    public boolean clinging() {return cling>0 && !ground;}
    public double wind() {return wind;}
    public Vec3d velocity() {return new Vec3d(vx,vy,vz);}
    public double speed() {return Math.sqrt(vx*vx+vy*vy+vz*vz);}
    /** Sideways speed relative to the view, for camera tilt. */
    public boolean walking() {return ground && !sliding && inX*inX+inZ*inZ>0;}

    private static double toward(double v,double target,double by) {return v<target?Math.min(target,v+by):Math.max(target,v-by);}
    private static double lerp(double a,double b,double t) {return a+(b-a)*MathHelper.clamp(t,0,1);}
    private void signal(Signal s,double strength) {if(listener!=null)listener.on(s,strength);}

    /** Runs the physics of one game tick and hands the wanted displacement to the vanilla move. */
    public void begin(EntityPlayer p,Input in) {
        readImpulse(p);
        look(p,in);
        ground=p.onGround;
        probeWall(p);
        if(in.jump)jumpAt=in.jumpAt;
        if(in.slideReleased)releaseAt=in.releaseAt;
        if(ground)land(in);
        // a release before the jump of the same tick must stay before it
        if(sliding && (in.slideReleased || !in.slideHeld) && !(in.jump && in.slideReleased && in.jumpAt<=in.releaseAt)) stopSlide();
        boolean enemy=!ground && enemyClose(p);
        presses(p,in,enemy);
        if(heavy && slamContact(p)) {
            if(in.jumpHeld) {heavy=false;signal(Signal.SLAMEND,slam);enemyReset();jump(in);slamCooldown=.25;}
            else if(bounce<=0)bounce=.15;
        }
        if(sliding && in.slideReleased)stopSlide();
        wantX=wantY=wantZ=0;
        double snap=snap(p),dt=tuning.step;
        for(remainder+=.05;remainder>=dt-1e-9;remainder-=dt) {
            update(in,dt);
            fixed(in,dt);
            wantX+=vx*dt;wantY+=vy*dt;wantZ+=vz*dt;
            if(snap>0) {
                double by=snap*Math.min(1,dt*10);
                wantY-=by;snap-=by;if(vy>0)vy=0;
            }
        }
        push(p);
    }
    /** Moves the body at a given velocity for this tick (vehicles). */
    public void carry(EntityPlayer p,Vec3d velocity) {
        vx=velocity.x;vy=velocity.y;vz=velocity.z;
        heavy=sliding=boost=false;ground=false;falling=true;
        wantX=vx*.05;wantY=vy*.05;wantZ=vz*.05;
        push(p);
    }
    /** Leaves a vehicle with a jump that keeps its speed for the next slide. */
    public void hop(double speed) {
        vx=vy=vz=0;boost=sliding=false;jump(new Input(0,0,true,true,false,false,false,false,0,0));
        preSlide=speed/(tuning.walk*tuning.step*4);preSlideDelay=.2;
    }
    private void push(EntityPlayer p) {
        startX=p.posX;startY=p.posY;startZ=p.posZ;begun=true;
        double s=tuning.scale;
        wantX*=s;wantY*=s;wantZ*=s;
        p.motionX=wantX;p.motionY=wantY;p.motionZ=wantZ;
        p.fallDistance=0;
    }
    /** After the vanilla move: velocity lost to blocks is lost here too. */
    public void finish(EntityPlayer p) {
        if(!begun)return;
        begun=false;
        if(Math.abs(p.posX-startX)<Math.abs(wantX)-1e-5)vx=0;
        if(Math.abs(p.posZ-startZ)<Math.abs(wantZ)-1e-5)vz=0;
        if(Math.abs(p.posY-startY)<Math.abs(wantY)-1e-5 || p.onGround && vy<0)vy=0;
        p.motionX=p.motionY=p.motionZ=0;
    }
    /** Forgets the state, e.g. after flying or swimming with vanilla movement. */
    public void rest(EntityPlayer p) {
        double k=20/tuning.scale;
        vx=p.motionX*k;vy=p.motionY*k;vz=p.motionZ*k;
        if(heavy)signal(Signal.SLAMEND,slam);
        if(sliding)signal(Signal.SLIDEEND,0);
        begun=boost=sliding=heavy=invulnerable=false;boostLeft=0;
        stamina=Math.min(300,stamina+70*.05*recovery);
    }
    private void readImpulse(EntityPlayer p) {
        double k=20/tuning.scale;
        // finish() leaves no motion, so whatever is here was added from outside: knockback, pistons, explosions
        vx+=p.motionX*k;vy+=p.motionY*k;vz+=p.motionZ*k;
    }
    private void look(EntityPlayer p,Input in) {
        double yaw=Math.toRadians(p.rotationYaw);
        lookX=-Math.sin(yaw);lookZ=Math.cos(yaw);
        double x=lookX*in.forward-lookZ*in.right,z=lookZ*in.forward+lookX*in.right,l=Math.max(1,Math.hypot(x,z));
        inX=x/l;inZ=z/l;
    }

    // ---- world probes
    private void probeWall(EntityPlayer p) {
        wall=false;
        if(ground)return;
        AxisAlignedBB box=p.getEntityBoundingBox();
        double reach=.35*tuning.scale,cx=(box.minX+box.maxX)/2,cz=(box.minZ+box.maxZ)/2,best=1e9;
        for(AxisAlignedBB b:p.world.getCollisionBoxes(p,box.grow(reach,-Math.min(.25,p.height*.3),reach))) {
            double dx=cx-MathHelper.clamp(cx,b.minX,b.maxX),dz=cz-MathHelper.clamp(cz,b.minZ,b.maxZ),d=Math.hypot(dx,dz);
            if(d<1e-4 || d>=best)continue;
            best=d;wall=true;wallX=dx/d;wallZ=dz/d;
        }
    }
    private boolean blockBelow(EntityPlayer p,double units) {
        AxisAlignedBB b=p.getEntityBoundingBox();
        return !p.world.getCollisionBoxes(p,new AxisAlignedBB(b.minX,b.minY-units*tuning.scale,b.minZ,b.maxX,b.minY,b.maxZ)).isEmpty();
    }
    private double snap(EntityPlayer p) {
        if(ground || jumping>0 || boost || heavy || vy>0)return 0;
        AxisAlignedBB b=p.getEntityBoundingBox();
        double reach=tuning.scale,drop=-reach;
        for(AxisAlignedBB floor:p.world.getCollisionBoxes(p,b.expand(0,-reach,0)))drop=floor.calculateYOffset(b,drop);
        return drop<=-reach?0:-drop/tuning.scale;
    }
    private boolean near(EntityPlayer p,AxisAlignedBB box) {
        for(EntityLivingBase e:p.world.getEntitiesWithinAABB(EntityLivingBase.class,box))
            if(e!=p && e.isEntityAlive() && e.canBeCollidedWith())return true;
        return false;
    }
    private boolean enemyClose(EntityPlayer p) {
        return near(p,p.getEntityBoundingBox().grow(.4*tuning.scale,0,.4*tuning.scale).expand(0,-.8*tuning.scale,0));
    }
    private boolean slamContact(EntityPlayer p) {
        AxisAlignedBB b=p.getEntityBoundingBox();double r=.75*tuning.scale;
        return near(p,new AxisAlignedBB(b.minX-r,b.minY-3*tuning.scale,b.minZ-r,b.maxX+r,b.minY+tuning.scale,b.maxZ+r));
    }

    // ---- key presses
    private void presses(EntityPlayer p,Input in,boolean enemy) {
        if(in.jump && jumpCooldown<=0) {
            if(enemy) {
                enemyReset();
                if(sliding || (in.jumpAt-releaseAt)*1e-9<.1)wind=.5;
                stepping=true;jump(in);
            } else if(!falling || bounce>0) jump(in);
        }
        if(in.slide && !sliding && (ground || sinceGround<.06 || sinceJump<.06 || blockBelow(p,.5)))startSlide();
        if(in.dash)dash();
        if(!ground) {
            if(in.jump && walls<3 && jumpCooldown<=0 && wall)wallJump();
            if(in.slide)startSlam(p);
        }
    }
    private boolean stepping;
    private void enemyReset() {walls=0;cling=0;}
    private void dash() {
        if(stamina<100) {signal(Signal.EXHAUSTED,0);return;}
        fromGround=ground;
        if(sliding)stopSlide();
        framesSinceSlide=Math.max(framesSinceSlide,4);
        boostLeft=100;storage=1;boost=true;ending=false;
        boolean still=inX==0 && inZ==0;
        dodgeX=still?lookX:inX;dodgeZ=still?lookZ:inZ;
        stamina-=100;
        if(heavy) {heavy=false;fallSpeed=0;signal(Signal.SLAMEND,slam);}
        invulnerable=true;
        signal(Signal.DASH,0);
    }
    private void startSlide() {
        slideSafety=1;sliding=true;boost=true;
        boolean still=inX==0 && inZ==0;
        dodgeX=still?lookX:inX;dodgeZ=still?lookZ:inZ;
        signal(Signal.SLIDE,0);
    }
    private void stopSlide() {
        if(!sliding)return;
        sliding=false;ending=true;framesSinceSlide=0;
        double l=Math.hypot(dodgeX,dodgeZ),s=Math.max(24,Math.sqrt(preX*preX+preY*preY+preZ*preZ));
        storedX=dodgeX/l*s;storedZ=dodgeZ/l*s;
        signal(Signal.SLIDEEND,0);
    }
    private void startSlam(EntityPlayer p) {
        if(fromGround && boost && !sliding) {fromGround=false;wind=.5;boost=false;}
        if(heavy || fallTime<=.5 || slamCooldown>0 || blockBelow(p,1.5))return;
        boost=false;boostLeft=0;
        if(sliding)stopSlide();
        falling=true;fallSpeed=-100;vx=vz=0;vy=-100;
        holding=true;heavy=true;slam=1;
        signal(Signal.SLAM,0);
    }
    private void land(Input in) {
        if(falling) {
            if(fallSpeed>-50)signal(Signal.LAND,-fallSpeed);else signal(Signal.IMPACT,-fallSpeed);
            if(jumpCooldown<=0)falling=false;
            fallSpeed=0;
        }
        if(heavy) {
            heavy=false;superJump=.1;
            signal(Signal.SLAMEND,slam);
        }
    }

    // ---- jumps
    private double lift(double factor) {return tuning.jump*1500*factor*tuning.step/tuning.mass;}
    private void jump(Input in) {
        fallTime=0;sinceJump=0;jumping=.25;falling=true;vy=0;
        if(sliding) {
            vy=lift(2);stopSlide();signal(Signal.JUMP,0);
        } else if(boost && (jumpAt-releaseAt)*1e-9>tuning.step*SLIDE_FRAMES) {
            if(stepping) {wind=.5;signal(Signal.DASHJUMP,0);}
            else if(stamina>=100) {stamina-=100;signal(Signal.DASHJUMP,0);}
            else {vx=inX*run;vz=inZ*run;signal(Signal.EXHAUSTED,0);}
            vy=lift(1.5);
        } else if(superJump>0 || bounce>0 || extraJump>0) {
            vy=lift(slam<5.5?3+(slam-1):12.5);signal(Signal.JUMP,slam);
        } else {vy=lift(2.6);signal(Signal.JUMP,0);}
        stored(dodgeX,dodgeZ,.5,false);
        jumpCooldown=.2;boost=false;bounce=0;stepping=false;
        if(heavy) {heavy=false;signal(Signal.SLAMEND,slam);}
    }
    /** Extra speed for a jump within a few frames of the end of a slide. */
    private void stored(double x,double z,double multiplier,boolean wallJump) {
        double since=(jumpAt-releaseAt)*1e-9;
        if(since<=0)return;
        int frame=(int)(since/tuning.step);
        if(frame==0 || frame>=SLIDE_FRAMES)return;
        double loss=wallJump?(SLIDE_FRAMES-frame+1.0)/SLIDE_FRAMES:1/Math.pow(2,frame-1);
        double gain=loss*multiplier*dashSpeed,l=Math.max(1e-6,Math.hypot(x,z));
        vx=storedX+x/l*gain;vz=storedZ+z/l*gain;
        double speed=speed();
        if(speed>100) {double k=100/speed;vx*=k;vy*=k;vz*=k;}
    }
    private void wallJump() {
        jumping=.25;walls++;
        signal(walls==3?Signal.LASTWALL:Signal.WALLJUMP,walls);
        if(sliding || (jumpAt-releaseAt)*1e-9<SLIDE_FRAMES*tuning.step) {
            double dot=dodgeX*wallX+dodgeZ*wallZ,x=dodgeX-2*dot*wallX,z=dodgeZ-2*dot*wallZ,l=Math.max(1e-6,Math.hypot(x,z));
            x=x/l+wallX*.35;z=z/l+wallZ*.35;l=Math.max(1e-6,Math.hypot(x,z));
            dodgeX=x/l;dodgeZ=z/l;
            double speed=speed();
            vx=dodgeX*speed;vy=0;vz=dodgeZ*speed;
            stored(dodgeX,dodgeZ,.75,true);
            vy=Math.max(vy,15);wind=.5;
        } else {
            boost=false;
            double force=2000*tuning.wallJump*tuning.step/tuning.mass;
            vx=wallX*force;vz=wallZ*force;vy=force;
        }
        if(heavy) {heavy=false;signal(Signal.SLAMEND,slam);}
        jumpCooldown=.1;
    }
    /** Thrown by an explosion or a hit. Velocity in units per second. */
    public void launch(Vec3d velocity) {
        jumping=.5;jumpCooldown=.2;boost=false;
        if(sliding)stopSlide();
        if(heavy) {heavy=false;fallSpeed=0;signal(Signal.SLAMEND,slam);}
        vx=velocity.x;vy=velocity.y;vz=velocity.z;
    }
    /** Blast from a point: strength falls off to nothing at the given distance, but not for someone who is jumping. */
    public void launchFrom(Vec3d body,Vec3d point,double strength,double distance) {
        Vec3d d=body.subtract(point);
        double far=d.length();
        d=far<1e-4?new Vec3d(0,1,0):d.scale(1/far);
        double power=strength*(jumping>0?distance:Math.max(0,distance-far));
        Vec3d v=new Vec3d(d.x*power,Math.max(vy,.5*power),d.z*power);
        if(v.length()>1000)v=v.normalize().scale(1000);
        launch(v.scale(8/tuning.mass));
    }
    public void wind(double seconds) {wind=seconds;}

    // ---- per frame part
    private void update(Input in,double dt) {
        jumpCooldown-=dt;jumping-=dt;sinceJump+=dt;
        if(ground) {fallTime=0;cling=0;sinceGround=0;}
        else {
            sinceGround+=dt;
            if(fallTime<1)fallTime+=dt*5;else falling=true;
            if(vy<-2)fallSpeed=vy;
            if(vy<-100)vy=-100;
            cling(dt);
        }
        if(superJump>0 && (superJump-=dt)<=0) {
            if(holding && in.slideHeld)signal(Signal.SHOCKWAVE,slam*2.25);
            extraJump=.306;holding=false;
        } else if(extraJump>0 && (extraJump-=dt)<=0 && bounce<=0)slam=0;
        if(bounce>0)bounce-=dt;
        if(heavy) {vx=vz=0;vy=-100;slam+=dt*5;}
        if(!in.slideHeld)holding=false;
        if(sliding && slideSafety>0)slideSafety-=dt*5;
        if(!sliding)stamina=Math.min(300,stamina+70*dt*recovery);
        if(slamCooldown>0)slamCooldown-=dt;
    }
    private void cling(double dt) {
        if(!wall || sliding || heavy || vy>=-1 || inX*wallX+inZ*wallZ>=-.1) return;
        vx=MathHelper.clamp(vx,-1,1);vz=MathHelper.clamp(vz,-1,1);vy=-2*cling;
        cling=toward(cling,50,dt*4);
    }

    // ---- fixed step part
    private void fixed(Input in,double dt) {
        double gravity=tuning.gravity;
        if(sliding) {
            if(slideSafety<=0) {
                if(Math.hypot(vx,vz)<10) {
                    slideSafety=toward(slideSafety,-.1,dt);
                    if(slideSafety<=-.1)stopSlide();
                } else slideSafety=0;
            }
            if(wall && vy<0)gravity*=.6;
        }
        if(!sliding) {
            framesSinceSlide++;
            double factor=speed()/24;
            if(heavy) {preSlideDelay=.2;preSlide=slam;}
            else if(!boost && falling && factor>preSlide) {preSlide=factor;preSlideDelay=.2;}
            else if((preSlideDelay-=dt)<=0) {preSlideDelay=.2;preSlide=factor;}
        }
        wind-=dt;
        if(boost)dodge(in,dt);else move(dt);
        if(!boost || boostLeft<=0) {preX=vx;preY=vy;preZ=vz;}
        if(!heavy)vy-=gravity*dt;
    }
    private void dodge(Input in,double dt) {
        if(sliding) {
            if(boostLeft<=0)invulnerable=false;
            double k=1;
            if(preSlide>1) {
                k=preSlide=Math.min(3,preSlide);
                if(ground)preSlide-=dt*preSlide;
                preSlideDelay=0;
            }
            if(boostLeft>0 && (storage-=dt)<=0)boostLeft=0;
            double side=MathHelper.clamp(in.right,-1,1)*5;
            vx=dodgeX*slideSpeed*k-lookZ*side;
            vz=dodgeZ*slideSpeed*k+lookX*side;
            return;
        }
        if(framesSinceSlide<=3)return;
        double keep=ending?vy:0;
        if(ground)fromGround=true;
        invulnerable=true;
        if(ending) {
            ending=false;
            if(!ground) {boost=false;return;}
        }
        if(boostLeft>0) {
            vx=dodgeX*dashSpeed;vz=dodgeZ*dashSpeed;vy=keep*3;
            boostLeft-=4;return;
        }
        vx=dodgeX*run;vz=dodgeZ*run;vy=keep;
        boost=false;
    }
    private void move(double dt) {
        ending=false;invulnerable=false;
        if(ground && jumping<=0) {
            walls=0;
            vx+=(inX*run-vx)*.25;vz+=(inZ*run-vz)*.25;
            return;
        }
        double w=wind>0?1:wind>-.25?-wind/.25:0;
        double length=Math.hypot(inX,inZ);
        if(length<=0)return;
        double accel=tuning.airAccel*lerp(1,4,w)*dt/tuning.mass,speed=Math.hypot(vx,vz);
        // each view axis has its own speed limit, that is what makes strafing gain speed
        double rx=-lookZ,rz=lookX,ax=0,az=0;
        double r=inX*rx+inZ*rz,f=inX*lookX+inZ*lookZ;
        for(int axis=0;axis<2;axis++) {
            double part=axis==0?r:f,dx=(axis==0?rx:lookX)*part,dz=(axis==0?rz:lookZ)*part;
            if(Math.abs(part)<1e-9)continue;
            double along=(vx*dx+vz*dz)/Math.abs(part),gain=accel;
            if(along+gain>run)gain=Math.max(0,run-along);
            ax+=dx*gain;az+=dz*gain;
        }
        double hx=speed>.001?vx/speed:inX,hz=speed>.001?vz/speed:inZ;
        double along=ax*hx+az*hz,k=along>0 && speed>run?lerp(.1,.4,1-w):1;
        ax+=hx*along*(k-1);az+=hz*along*(k-1);
        double rest=Math.pow(Math.max(0,1-Math.hypot(ax,az)/(accel+1e-4)),3);
        double limit=tuning.airAccel/tuning.mass*dt*lerp(1,2,w)*rest;
        double sx=inX*speed-vx,sz=inZ*speed-vz,back=sx*hx+sz*hz;
        if(back*speed<0) {
            double scale=lerp(.4,1,1-w)-1;
            sx+=hx*back*scale;sz+=hz*back*scale;
        }
        double steer=Math.hypot(sx,sz);
        if(steer>limit) {sx*=limit/steer;sz*=limit/steer;}
        vx+=ax+sx;vz+=az+sz;
    }
}

package com.electrifiedded.archaiclib.modern.client;

import java.nio.FloatBuffer;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.BufferUtils;

/**
 * Models that are thrown, turn about the axis across their way, bounce and come to rest on a flat side: limbs, meat,
 * rubble. Steps of 1/60 second; speeds are in blocks per step. Client only.
 */
@SideOnly(Side.CLIENT)
public final class TumblingParts {
    private TumblingParts() {}
    public static int limit=500;

    public static final class Part {
        /** BakedSkin and its texture. */
        public ResourceLocation model,texture;
        /** Blocks for one unit of the model; ratio: its height to its width, for the distance it lies from the ground. */
        public float scale=.02f,ratio=1,bounce=.5f,gravity=-.004f,turnRate=.2f,most=.16f;
        /** Randomness of the bounces, about 0.1. */
        public float scatter=.1f;
        public double x,y,z,vx,vy,vz,oldX,oldY,oldZ;
        /** Rotation, three rows of three. */
        public float[] turn={1,0,0,0,1,0,0,0,1};
        public boolean landFlat=true,resting;
        /** Gone at the first thing it meets, after struck. */
        public boolean bursts;
        /** Steps after which it is gone, and from which on it shrinks (0: never). */
        public int life=2400,shrink,age,hits;
        /** Called after each step while it moves, and on each bounce. */
        public Consumer<Part> trail,struck;
        public int tint;
        private float slope;
        private float[] spin={1,0,0,0,1,0,0,0,1},flat,start;
        public double speed() {return Math.sqrt(vx*vx+vy*vy+vz*vz);}
    }
    private static final List<Part> PARTS=new ArrayList<>();
    private static final Random RANDOM=new Random();
    private static final FloatBuffer MATRIX=BufferUtils.createFloatBuffer(16);
    private static World world;
    private static long last;
    private static float owed;
    private static boolean listening;

    public static void add(Part p) {
        if(!listening) {listening=true;MinecraftForge.EVENT_BUS.register(TumblingParts.class);}
        World now=Minecraft.getMinecraft().world;
        if(now!=world) {PARTS.clear();world=now;}
        if(now==null)return;
        p.oldX=p.x;p.oldY=p.y;p.oldZ=p.z;
        p.spin=axis(p,p.turnRate);
        PARTS.add(p);
        if(PARTS.size()>limit)PARTS.remove(0);
    }

    /** a * b for rows of three. */
    public static float[] multiply(float[] a,float[] b) {
        float[] m=new float[9];
        for(int r=0;r<3;r++)for(int c=0;c<3;c++)m[r*3+c]=a[r*3]*b[c]+a[r*3+1]*b[3+c]+a[r*3+2]*b[6+c];
        return m;
    }
    public static float[] rotation(double x,double y,double z,double angle) {
        double l=Math.sqrt(x*x+y*y+z*z);
        if(l<1e-9)return new float[]{1,0,0,0,1,0,0,0,1};
        x/=l;y/=l;z/=l;
        double c=Math.cos(angle),s=Math.sin(angle),k=1-c;
        return new float[]{(float)(c+x*x*k),(float)(x*y*k-z*s),(float)(x*z*k+y*s),(float)(y*x*k+z*s),(float)(c+y*y*k),(float)(y*z*k-x*s),
            (float)(z*x*k-y*s),(float)(z*y*k+x*s),(float)(c+z*z*k)};
    }
    /** Cross(-velocity, up): it rolls the way it goes. */
    private static float[] axis(Part p,double angle) {return rotation(p.vz,0,-p.vx,angle);}

    private static float[] settle(float[] m,int up) {
        // the own y axis of the part goes to the vertical, the rest follows the way it lies
        double fx=m[2],fz=m[8],l=Math.sqrt(fx*fx+fz*fz);
        if(l<1e-4) {fx=1;fz=0;l=1;}
        fx/=l;fz/=l;
        return new float[]{(float)(up*fz),0,(float)fx,0,up,0,(float)(-up*fx),0,(float)fz};
    }

    private static void step(Part p) {
        p.age++;
        if(p.shrink>0 && p.age>p.shrink)p.scale*=.97f;
        if(p.resting) {
            if(p.age%40==0 && world.rayTraceBlocks(new Vec3d(p.x,p.y,p.z),new Vec3d(p.x,p.y-2*p.scale-.15,p.z),false,true,false)==null)p.resting=false;
            else return;
        }
        p.oldX=p.x;p.oldY=p.y;p.oldZ=p.z;
        Vec3d from=new Vec3d(p.x,p.y,p.z);
        RayTraceResult wall=world.rayTraceBlocks(from,from.add(p.vx,p.vy,p.vz),false,true,false);
        if(wall!=null && wall.sideHit!=null) {
            Vec3i n=wall.sideHit.getDirectionVec();
            p.x=wall.hitVec.x+n.getX()*.03;p.y=wall.hitVec.y+n.getY()*.03;p.z=wall.hitVec.z+n.getZ()*.03;
            if(n.getY()<=0 && !p.bursts) {
                if(n.getX()!=0)p.vx*=-p.bounce;
                if(n.getY()!=0)p.vy*=-p.bounce;
                if(n.getZ()!=0)p.vz*=-p.bounce;
                p.spin=axis(p,p.turnRate);
                p.hits++;
                if(p.struck!=null)p.struck.accept(p);
            }
        } else {p.x+=p.vx;p.y+=p.vy;p.z+=p.vz;}
        p.vy=Math.max(-p.most,p.vy+p.gravity);
        if(p.bursts) {
            p.turn=multiply(p.spin,p.turn);
            if(wall!=null) {if(p.struck!=null)p.struck.accept(p);p.age=p.life+1;}
            else if(p.trail!=null)p.trail.accept(p);
            return;
        }
        if(p.slope==0)p.turn=multiply(p.spin,p.turn);
        double gap=(2-Math.abs(p.turn[4])*(2-p.ratio*2))*p.scale;
        RayTraceResult floor=world.rayTraceBlocks(new Vec3d(p.x,p.y+.05,p.z),new Vec3d(p.x,p.y-gap,p.z),false,true,false);
        if(floor!=null || p.slope>0) {
            double ground=floor==null?p.y-gap:floor.hitVec.y;
            if(p.slope==0) {
                p.hits++;
                if(p.struck!=null)p.struck.accept(p);
                if(p.vy<-.046) {
                    // Vector3.Reflect about a normal that leans a little
                    double nx=(RANDOM.nextFloat()*2-1)*p.scatter,nz=(RANDOM.nextFloat()*2-1)*p.scatter,d=2*(p.vx*nx+p.vy+p.vz*nz);
                    p.vx=(p.vx-d*nx)*.94;p.vz=(p.vz-d*nz)*.94;p.vy=(p.vy-d)*p.bounce;
                } else {p.vx*=.75;p.vy=0;p.vz*=.75;}
                p.turnRate=Math.max(Math.abs(p.turnRate),.25f);
                p.spin=axis(p,p.turnRate);
            }
            p.y=ground+gap;
            if(Math.abs(p.vx)+Math.abs(p.vz)<.0046 && p.vy<.03 || p.slope>0) {
                if(p.landFlat) {
                    if(p.slope==0) {p.start=p.turn;p.flat=settle(p.turn,RANDOM.nextBoolean()?1:-1);}
                    p.slope+=.1f;
                    float[] m=new float[9];
                    for(int i=0;i<9;i++)m[i]=p.start[i]+(p.flat[i]-p.start[i])*Math.min(1,p.slope);
                    p.turn=square(m);
                } else p.slope+=.3f;
                p.vx=p.vz=0;
                if(p.slope>=1) {p.resting=true;p.slope=0;p.vy=0;}
            }
        }
        if(p.trail!=null)p.trail.accept(p);
    }
    /** Back to a rotation after blending. */
    private static float[] square(float[] m) {
        double x=m[1],y=m[4],z=m[7],l=Math.max(1e-6,Math.sqrt(x*x+y*y+z*z));
        x/=l;y/=l;z/=l;
        double fx=m[2],fy=m[5],fz=m[8],d=fx*x+fy*y+fz*z;
        fx-=d*x;fy-=d*y;fz-=d*z;
        l=Math.sqrt(fx*fx+fy*fy+fz*fz);
        if(l<1e-4) {fx=y;fy=z;fz=x;d=fx*x+fy*y+fz*z;fx-=d*x;fy-=d*y;fz-=d*z;l=Math.max(1e-6,Math.sqrt(fx*fx+fy*fy+fz*fz));}
        fx/=l;fy/=l;fz/=l;
        return new float[]{(float)(y*fz-z*fy),(float)x,(float)fx,(float)(z*fx-x*fz),(float)y,(float)fy,(float)(x*fy-y*fx),(float)z,(float)fz};
    }

    @SubscribeEvent public static void draw(RenderWorldLastEvent event) {
        Minecraft mc=Minecraft.getMinecraft();
        long now=System.nanoTime();
        owed+=mc.isGamePaused()?0:Math.min(6,(now-last)*60e-9f);
        last=now;
        if(mc.world!=world)PARTS.clear();
        Entity eye=mc.getRenderViewEntity();
        if(PARTS.isEmpty() || eye==null) {owed=0;return;}
        while(owed>=1) {
            owed--;
            for(int i=PARTS.size()-1;i>=0;i--) {
                Part p=PARTS.get(i);
                step(p);
                if(p.age>p.life || !world.isBlockLoaded(new BlockPos(p.x,p.y,p.z)))PARTS.remove(i);
            }
        }
        float t=event.getPartialTicks();
        double cx=eye.lastTickPosX+(eye.posX-eye.lastTickPosX)*t,cy=eye.lastTickPosY+(eye.posY-eye.lastTickPosY)*t,
            cz=eye.lastTickPosZ+(eye.posZ-eye.lastTickPosZ)*t;
        mc.entityRenderer.enableLightmap();
        RenderHelper.enableStandardItemLighting();
        GlStateManager.enableRescaleNormal();GlStateManager.disableCull();GlStateManager.color(1,1,1,1);
        ResourceLocation bound=null;
        for(Part p:PARTS) {
            double x=p.x-cx,y=p.y-cy,z=p.z-cz;
            double far=x*x+y*y+z*z;
            // nothing right on the lens
            if(far>80*80 || p.bursts && far<1.2)continue;
            int light=world.getCombinedLight(new BlockPos(p.x,p.y+.1,p.z),0);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,light&0xFFFF,light>>>16);
            if(!p.texture.equals(bound))mc.getTextureManager().bindTexture(bound=p.texture);
            float[] m=p.turn;
            float s=p.scale;
            MATRIX.clear();
            MATRIX.put(new float[]{m[0]*s,m[3]*s,m[6]*s,0,m[1]*s,m[4]*s,m[7]*s,0,m[2]*s,m[5]*s,m[8]*s,0,(float)x,(float)y,(float)z,1});
            MATRIX.flip();
            GlStateManager.pushMatrix();
            GlStateManager.multMatrix(MATRIX);
            if(p.tint!=0)GlStateManager.color((p.tint>>16&255)/255f,(p.tint>>8&255)/255f,(p.tint&255)/255f,1);
            BakedSkinRenderer.draw(p.model,0);
            if(p.tint!=0)GlStateManager.color(1,1,1,1);
            GlStateManager.popMatrix();
        }
        GlStateManager.enableCull();GlStateManager.disableRescaleNormal();
        RenderHelper.disableStandardItemLighting();
        mc.entityRenderer.disableLightmap();
    }
}

package com.electrifiedded.archaiclib.modern.client;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.opengl.GL11;
import static net.minecraft.client.renderer.GlStateManager.*;

/**
 * Particle prefabs of Unity games in the world, from the numbers of tools/unity_particles.py: bursts and rates, cone
 * and sphere, size and colour over the life, spin, speed limit, bouncing meshes, sub emitters. Also marks on walls
 * (bullet holes, blood) and tracers. Moved once a frame; everything is dropped when the world changes.
 */
@SideOnly(Side.CLIENT)
public final class UnityParticles {
    private UnityParticles() {}
    /** Most particles and most marks at one time; the oldest marks go first. */
    public static int maxParticles=12000,maxMarks=3000;

    private static final class Kind {
        ResourceLocation texture;
        boolean add,lit,loop,child,cone;
        float[] low,high,life,speed,size,turn,spin,grow,limit;
        float[][] fade;
        float delay,length,gravity,screen,rate,angle,radius,chaos,dampen,bounce,drag;
        float[][] bursts;
        int[][] sub;
        /** x y z u v nx ny nz of triangle corners; null: a square facing the camera. */
        float[] mesh;
        boolean collides;
        Kind(JsonObject o) {
            Gson g=new Gson();
            texture=new ResourceLocation(o.get("texture").getAsString());
            add=flag(o,"add");lit=flag(o,"lit");loop=flag(o,"loop");child=flag(o,"child");
            low=g.fromJson(o.get("low"),float[].class);high=g.fromJson(o.get("high"),float[].class);
            life=g.fromJson(o.get("life"),float[].class);speed=g.fromJson(o.get("speed"),float[].class);
            size=g.fromJson(o.get("size"),float[].class);turn=g.fromJson(o.get("turn"),float[].class);
            spin=g.fromJson(o.get("spin"),float[].class);grow=g.fromJson(o.get("grow"),float[].class);
            limit=g.fromJson(o.get("limit"),float[].class);fade=g.fromJson(o.get("fade"),float[][].class);
            bursts=g.fromJson(o.get("bursts"),float[][].class);sub=g.fromJson(o.get("sub"),int[][].class);
            delay=number(o,"delay");length=number(o,"length");gravity=number(o,"gravity");screen=number(o,"screen");rate=number(o,"rate");
            angle=(float)Math.toRadians(number(o,"angle"));radius=number(o,"radius");chaos=number(o,"chaos");dampen=number(o,"dampen");
            cone=o.has("shape") && o.get("shape").getAsString().equals("cone");
            collides=o.has("bounce");bounce=number(o,"bounce");drag=number(o,"drag");
            if(o.has("mesh"))mesh=o.get("mesh").isJsonArray()?g.fromJson(o.get("mesh"),float[].class):o.get("mesh").getAsString().equals("sphere")?ball():
                new float[]{-.5f,-.5f,0,0,1,0,0,1, .5f,-.5f,0,1,1,0,0,1, .5f,.5f,0,1,0,0,0,1, -.5f,-.5f,0,0,1,0,0,1, .5f,.5f,0,1,0,0,0,1, -.5f,.5f,0,0,0,0,0,1};
        }
        private static boolean flag(JsonObject o,String k) {return o.has(k) && o.get(k).getAsBoolean();}
        private static float number(JsonObject o,String k) {return o.has(k)?o.get(k).getAsFloat():0;}
        /** Sphere one unit across. */
        private static float[] ball() {
            int n=16,m=8,at=0;
            float[] out=new float[n*m*6*8];
            int[][] corner={{0,0},{0,1},{1,1},{0,0},{1,1},{1,0}};
            for(int i=0;i<n;i++)for(int j=0;j<m;j++)for(int[] c:corner) {
                double a=(i+c[0])*2*Math.PI/n,b=(j+c[1])*Math.PI/m;
                float x=(float)(Math.sin(b)*Math.cos(a)),y=(float)Math.cos(b),z=(float)(Math.sin(b)*Math.sin(a));
                for(float f:new float[]{x/2,y/2,z/2,(float)(i+c[0])/n,(float)(j+c[1])/m,x,y,z})out[at++]=f;
            }
            return out;
        }
    }

    /** All systems of one prefab. */
    public static final class Effect {
        private final List<Kind> kinds=new ArrayList<>();
        public Effect(JsonArray systems) {systems.forEach(e->kinds.add(new Kind(e.getAsJsonObject())));}
    }

    private static final class Particle {
        double x,y,z,vx,vy,vz;
        float age,life,size,turn,spin,ax,ay,az,light=1;
        float[] color;
        Emitter[] trails;
        boolean still;
    }
    private static final class Emitter {
        final Effect effect;final Kind kind;final float scale;final float[] tint;
        double x,y,z,dx,dy,dz,px,py,pz;
        float time;double owed;boolean started,done;
        final List<Particle> alive=new ArrayList<>();
        Emitter(Effect e,Kind k,float s,float[] t) {effect=e;kind=k;scale=s;tint=t;}
    }
    private static final class Mark {
        ResourceLocation texture;double x,y,z;double[] corners;float[] color;BlockPos on;float light;
    }
    private static final class Line {double ax,ay,az,bx,by,bz;float age,life,width;float[] from,to;}

    private static final Random RANDOM=new Random();
    private static final List<Emitter> EMITTERS=new ArrayList<>();
    private static final ArrayDeque<Mark> MARKS=new ArrayDeque<>();
    private static final List<Line> LINES=new ArrayList<>();
    private static World world;
    private static long last;
    private static int count,frame;
    private static boolean listening;

    private static boolean ready() {
        if(!listening) {listening=true;MinecraftForge.EVENT_BUS.register(UnityParticles.class);}
        World now=Minecraft.getMinecraft().world;
        if(now!=world) {clear();world=now;}
        return now!=null;
    }
    public static void clear() {EMITTERS.clear();MARKS.clear();LINES.clear();count=0;}
    private static float range(float[] r) {return r[0]+RANDOM.nextFloat()*(r[1]-r[0]);}
    private static float over(float[] f,float age) {
        float t=Math.min(.9999f,Math.max(0,age))*(f.length-1);int i=(int)t;
        return f[i]+(f[i+1]-f[i])*(t-i);
    }

    /**
     * Plays an effect once.
     * @param dx dy dz where its cone points
     * @param tint start colour of the first system instead of its own, or null
     * @param scale blocks per unit of the game
     */
    public static void play(Effect effect,double x,double y,double z,double dx,double dy,double dz,float[] tint,float scale) {
        if(!ready())return;
        double l=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(l<1e-6) {dy=1;l=1;}
        boolean first=true;
        for(Kind k:effect.kinds) {
            if(k.child)continue;
            Emitter e=new Emitter(effect,k,scale,first?tint:null);first=false;
            e.x=x;e.y=y;e.z=z;e.dx=dx/l;e.dy=dy/l;e.dz=dz/l;
            EMITTERS.add(e);
        }
    }
    /** A picture on the face of a block that stays until the block goes; size in blocks. */
    public static void mark(ResourceLocation texture,BlockPos on,double x,double y,double z,EnumFacing face,float size,float r,float g,float b,float a) {
        if(!ready())return;
        Mark m=new Mark();
        m.texture=texture;m.on=on;m.color=new float[]{r,g,b,a};
        Vec3i n=face.getDirectionVec();
        double lift=.004+RANDOM.nextFloat()*.006;
        m.x=x+n.getX()*lift;m.y=y+n.getY()*lift;m.z=z+n.getZ()*lift;
        double turn=RANDOM.nextDouble()*Math.PI*2;
        m.corners=new double[12];
        for(int i=0;i<4;i++) {
            double c=Math.cos(turn+Math.PI/4+i*Math.PI/2)*size*.7071,s=Math.sin(turn+Math.PI/4+i*Math.PI/2)*size*.7071;
            double[] p=face.getAxis()==EnumFacing.Axis.Y?new double[]{c,0,s}:face.getAxis()==EnumFacing.Axis.X?new double[]{0,c,s}:new double[]{c,s,0};
            System.arraycopy(p,0,m.corners,i*3,3);
        }
        m.light=light(m.x,m.y,m.z);
        MARKS.add(m);
        while(MARKS.size()>maxMarks)MARKS.poll();
    }
    /** A beam that fades within life seconds, r g b a at both ends. */
    public static void line(double ax,double ay,double az,double bx,double by,double bz,float width,float life,float[] from,float[] to) {
        if(!ready())return;
        Line l=new Line();
        l.ax=ax;l.ay=ay;l.az=az;l.bx=bx;l.by=by;l.bz=bz;l.width=width;l.life=life;l.from=from;l.to=to;
        LINES.add(l);
    }

    private static float light(double x,double y,double z) {
        BlockPos p=new BlockPos(x,y,z);
        if(!world.isBlockLoaded(p))return 1;
        int l=world.getCombinedLight(p,0);
        float sky=(l>>20&15)/15f*world.getSunBrightness(1),block=(l>>4&15)/15f;
        float v=Math.max(sky,block);
        return Math.min(1,.06f+.94f*v*(.4f+.6f*v)+Minecraft.getMinecraft().gameSettings.gammaSetting*.1f);
    }

    private static void spawn(Emitter e) {
        if(count>=maxParticles)return;
        Kind k=e.kind;
        Particle p=new Particle();
        // Two axes across the direction of the emitter.
        double ux=Math.abs(e.dy)>.9?1:0,uy=ux==1?0:1,rx=uy*e.dz,ry=-ux*e.dz,rz=ux*e.dy-uy*e.dx,l=Math.sqrt(rx*rx+ry*ry+rz*rz);
        rx/=l;ry/=l;rz/=l;
        double sx=ry*e.dz-rz*e.dy,sy=rz*e.dx-rx*e.dz,sz=rx*e.dy-ry*e.dx;
        double hx=RANDOM.nextGaussian(),hy=RANDOM.nextGaussian(),hz=RANDOM.nextGaussian(),h=Math.max(1e-6,Math.sqrt(hx*hx+hy*hy+hz*hz));
        hx/=h;hy/=h;hz/=h;
        double ox,oy,oz,vx,vy,vz;
        if(k.cone) {
            double a=RANDOM.nextDouble()*Math.PI*2,d=Math.sqrt(RANDOM.nextDouble()),c=Math.cos(a)*d,s=Math.sin(a)*d,tan=Math.tan(Math.min(1.5,k.angle));
            ox=(rx*c+sx*s)*k.radius;oy=(ry*c+sy*s)*k.radius;oz=(rz*c+sz*s)*k.radius;
            vx=e.dx+(rx*c+sx*s)*tan;vy=e.dy+(ry*c+sy*s)*tan;vz=e.dz+(rz*c+sz*s)*tan;
        } else {
            double d=Math.cbrt(RANDOM.nextDouble())*k.radius;
            ox=hx*d;oy=hy*d;oz=hz*d;vx=hx;vy=hy;vz=hz;
        }
        if(k.chaos>0) {
            double wx=RANDOM.nextGaussian(),wy=RANDOM.nextGaussian(),wz=RANDOM.nextGaussian();
            vx+=(wx-vx)*k.chaos;vy+=(wy-vy)*k.chaos;vz+=(wz-vz)*k.chaos;
        }
        double v=Math.max(1e-6,Math.sqrt(vx*vx+vy*vy+vz*vz)),s=range(k.speed)*e.scale/v;
        p.x=e.x+ox*e.scale;p.y=e.y+oy*e.scale;p.z=e.z+oz*e.scale;
        p.vx=vx*s;p.vy=vy*s;p.vz=vz*s;
        p.life=Math.max(.001f,range(k.life));p.size=range(k.size)*e.scale;p.turn=range(k.turn);
        if(k.spin!=null)p.spin=range(k.spin);
        p.ax=(float)hx;p.ay=(float)hy;p.az=(float)hz;
        float f=RANDOM.nextFloat();
        p.color=new float[4];
        for(int i=0;i<4;i++)p.color[i]=e.tint!=null?e.tint[i]:k.low[i]+(k.high[i]-k.low[i])*f;
        if(k.sub!=null) {
            List<Emitter> t=new ArrayList<>();
            for(int[] link:k.sub)if(link[1]==0) {
                Emitter c=new Emitter(e.effect,e.effect.kinds.get(link[0]),e.scale,null);
                c.x=c.px=p.x;c.y=c.py=p.y;c.z=c.pz=p.z;c.dy=1;c.started=true;
                t.add(c);
            }
            p.trails=t.toArray(new Emitter[0]);
        }
        e.alive.add(p);count++;
    }

    private static void move(Emitter e,float dt,List<Emitter> born) {
        Kind k=e.kind;
        float before=e.time-k.delay;
        e.time+=dt;
        float now=e.time-k.delay;
        if(!e.done && now>=0) {
            if(k.bursts!=null)for(float[] b:k.bursts)if((before<b[0] || !e.started) && now>=b[0])for(int i=0;i<b[1];i++)spawn(e);
            e.started=true;
            if(k.rate>0) {
                // Spread along the way since the last frame, so that trails have no gaps.
                e.owed+=k.rate*dt;
                int n=(int)e.owed;e.owed-=n;
                double tx=e.x,ty=e.y,tz=e.z;
                for(int i=0;i<n;i++) {
                    double f=k.child?(i+1.)/n:1;
                    if(k.child) {e.x=e.px+(tx-e.px)*f;e.y=e.py+(ty-e.py)*f;e.z=e.pz+(tz-e.pz)*f;}
                    spawn(e);
                }
                e.x=tx;e.y=ty;e.z=tz;
            }
            e.px=e.x;e.py=e.y;e.pz=e.z;
            if(!k.loop && now>k.length)e.done=true;
        }
        for(int i=e.alive.size()-1;i>=0;i--) {
            Particle p=e.alive.get(i);
            p.age+=dt;
            if(p.age>=p.life) {
                if(p.trails!=null)for(Emitter t:p.trails)t.done=true;
                e.alive.set(i,e.alive.get(e.alive.size()-1));e.alive.remove(e.alive.size()-1);count--;
                continue;
            }
            if(p.still)continue;
            float age=p.age/p.life;
            p.vy-=9.81*k.gravity*e.scale*dt;
            if(k.limit!=null) {
                double v=Math.sqrt(p.vx*p.vx+p.vy*p.vy+p.vz*p.vz),most=over(k.limit,age)*e.scale;
                if(v>most) {
                    double f=(most+(v-most)*Math.pow(1-k.dampen,dt*50))/v;
                    p.vx*=f;p.vy*=f;p.vz*=f;
                }
            }
            double nx=p.x+p.vx*dt,ny=p.y+p.vy*dt,nz=p.z+p.vz*dt;
            if(k.collides) {
                RayTraceResult hit=world.rayTraceBlocks(new Vec3d(p.x,p.y,p.z),new Vec3d(nx,ny,nz),false,true,false);
                if(hit!=null && hit.sideHit!=null) {
                    Vec3i n=hit.sideHit.getDirectionVec();
                    double into=p.vx*n.getX()+p.vy*n.getY()+p.vz*n.getZ(),keep=1-k.drag;
                    p.vx=(p.vx-n.getX()*into)*keep-n.getX()*into*k.bounce;
                    p.vy=(p.vy-n.getY()*into)*keep-n.getY()*into*k.bounce;
                    p.vz=(p.vz-n.getZ()*into)*keep-n.getZ()*into*k.bounce;
                    nx=hit.hitVec.x+n.getX()*.02;ny=hit.hitVec.y+n.getY()*.02;nz=hit.hitVec.z+n.getZ()*.02;
                    if(n.getY()>0 && p.vx*p.vx+p.vy*p.vy+p.vz*p.vz<.6) {
                        p.still=true;
                        if(p.trails!=null)for(Emitter t:p.trails)t.done=true;
                    }
                }
                p.turn+=dt*Math.min(12,2*(float)Math.sqrt(p.vx*p.vx+p.vy*p.vy+p.vz*p.vz));
            }
            p.x=nx;p.y=ny;p.z=nz;p.turn+=p.spin*dt;
            if(p.trails!=null)for(Emitter t:p.trails) {
                t.x=nx;t.y=ny;t.z=nz;
                if(t.time==0)born.add(t);
            }
        }
    }

    @SubscribeEvent public static void draw(RenderWorldLastEvent event) {
        Minecraft mc=Minecraft.getMinecraft();
        if(!ready())return;
        long now=System.nanoTime();
        float dt=mc.isGamePaused()?0:Math.min(.05f,(now-last)/1e9f);last=now;
        if(EMITTERS.isEmpty() && MARKS.isEmpty() && LINES.isEmpty())return;
        frame++;
        List<Emitter> born=new ArrayList<>();
        if(dt>0) {
            for(Emitter e:EMITTERS)move(e,dt,born);
            EMITTERS.addAll(born);
            EMITTERS.removeIf(e->e.done && e.alive.isEmpty());
        }
        Entity eye=mc.getRenderViewEntity();
        float part=event.getPartialTicks();
        double cx=eye.lastTickPosX+(eye.posX-eye.lastTickPosX)*part,cy=eye.lastTickPosY+(eye.posY-eye.lastTickPosY)*part,cz=eye.lastTickPosZ+(eye.posZ-eye.lastTickPosZ)*part;
        OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);disableTexture2D();OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        RenderHelper.disableStandardItemLighting();
        disableLighting();disableCull();enableBlend();enableDepth();alphaFunc(GL11.GL_GREATER,.004f);
        boolean fog=GL11.glIsEnabled(GL11.GL_FOG);
        try {
            marks(mc,cx,cy,cz);
            // Solid pieces first, then what blends.
            for(int pass=0;pass<2;pass++)for(Emitter e:EMITTERS)if(!e.alive.isEmpty() && (e.kind.mesh!=null && e.kind.lit)==(pass==0))particles(mc,e,cx,cy,cz);
            lines(mc,dt,cx,cy,cz);
        } finally {
            depthMask(true);enableCull();disableBlend();enableTexture2D();shadeModel(GL11.GL_FLAT);
            blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);alphaFunc(GL11.GL_GREATER,.1f);color(1,1,1,1);
            if(fog)enableFog();
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);enableTexture2D();OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        }
    }

    private static void marks(Minecraft mc,double cx,double cy,double cz) {
        if(MARKS.isEmpty())return;
        if(frame%20==0)MARKS.removeIf(m->{
            if(world.isBlockLoaded(m.on) && world.isAirBlock(m.on))return true;
            m.light=light(m.x,m.y,m.z);
            return false;
        });
        blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        depthMask(false);enablePolygonOffset();doPolygonOffset(-1,-2);
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        Set<ResourceLocation> textures=new LinkedHashSet<>();
        for(Mark m:MARKS)textures.add(m.texture);
        for(ResourceLocation t:textures) {
            mc.getTextureManager().bindTexture(t);
            b.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_COLOR);
            for(Mark m:MARKS) {
                double x=m.x-cx,y=m.y-cy,z=m.z-cz;
                if(!m.texture.equals(t) || x*x+y*y+z*z>4096)continue;
                for(int i=0;i<4;i++)b.pos(x+m.corners[i*3],y+m.corners[i*3+1],z+m.corners[i*3+2]).tex(i==0||i==3?1:0,i<2?0:1)
                    .color(m.color[0]*m.light,m.color[1]*m.light,m.color[2]*m.light,m.color[3]).endVertex();
            }
            Tessellator.getInstance().draw();
        }
        doPolygonOffset(0,0);disablePolygonOffset();
    }

    private static void particles(Minecraft mc,Emitter e,double cx,double cy,double cz) {
        Kind k=e.kind;
        mc.getTextureManager().bindTexture(k.texture);
        depthMask(k.mesh!=null && k.lit);
        blendFunc(GL11.GL_SRC_ALPHA,k.add?GL11.GL_ONE:GL11.GL_ONE_MINUS_SRC_ALPHA);
        if(k.add)disableFog();
        float rx=ActiveRenderInfo.getRotationX(),rz=ActiveRenderInfo.getRotationZ(),ux=ActiveRenderInfo.getRotationYZ(),uy=ActiveRenderInfo.getRotationXZ(),uz=ActiveRenderInfo.getRotationXY();
        double cap=k.screen*2*Math.tan(Math.toRadians(mc.gameSettings.fovSetting/2));
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        b.begin(k.mesh==null?GL11.GL_QUADS:GL11.GL_TRIANGLES,DefaultVertexFormats.POSITION_TEX_COLOR);
        for(Particle p:e.alive) {
            float age=p.age/p.life,size=p.size*(k.grow==null?1:over(k.grow,age));
            double x=p.x-cx,y=p.y-cy,z=p.z-cz;
            float cr=p.color[0],cg=p.color[1],cb=p.color[2],ca=p.color[3];
            if(k.fade!=null) {
                float t=Math.min(.9999f,age)*(k.fade.length-1),f=t-(int)t;
                float[] a=k.fade[(int)t],c=k.fade[(int)t+1];
                cr*=a[0]+(c[0]-a[0])*f;cg*=a[1]+(c[1]-a[1])*f;cb*=a[2]+(c[2]-a[2])*f;ca*=a[3]+(c[3]-a[3])*f;
            }
            if(k.lit) {
                if((frame+p.hashCode())%8==0 || p.light==1)p.light=light(p.x,p.y+.1,p.z);
                cr*=p.light;cg*=p.light;cb*=p.light;
            }
            cr=Math.min(1,cr);cg=Math.min(1,cg);cb=Math.min(1,cb);ca=Math.min(1,ca);
            float c=MathHelper.cos(p.turn),s=MathHelper.sin(p.turn);
            if(k.mesh==null) {
                size=(float)Math.min(size,cap*Math.sqrt(x*x+y*y+z*z))/2;
                for(int i=0;i<4;i++) {
                    float u=i==0||i==3?-1:1,v=i<2?-1:1,q=(u*c-v*s)*size,w=(u*s+v*c)*size;
                    b.pos(x+rx*q+ux*w,y+uy*w,z+rz*q+uz*w).tex(u*.5+.5,.5-v*.5).color(cr,cg,cb,ca).endVertex();
                }
            } else {
                float[] m=k.mesh;
                float d=1-c;
                for(int i=0;i<m.length;i+=8) {
                    // Rodrigues: turn around the axis of the particle.
                    float dot=(m[i]*p.ax+m[i+1]*p.ay+m[i+2]*p.az)*d;
                    double qx=m[i]*c+(p.ay*m[i+2]-p.az*m[i+1])*s+p.ax*dot,qy=m[i+1]*c+(p.az*m[i]-p.ax*m[i+2])*s+p.ay*dot,qz=m[i+2]*c+(p.ax*m[i+1]-p.ay*m[i])*s+p.az*dot;
                    b.pos(x+qx*size,y+qy*size,z+qz*size).tex(m[i+3],m[i+4]).color(cr,cg,cb,ca).endVertex();
                }
            }
        }
        Tessellator.getInstance().draw();
        if(k.add)enableFog();
    }

    private static void lines(Minecraft mc,float dt,double cx,double cy,double cz) {
        LINES.removeIf(l->(l.age+=dt)>=l.life);
        if(LINES.isEmpty())return;
        depthMask(false);disableTexture2D();shadeModel(GL11.GL_SMOOTH);
        blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_COLOR);
        for(Line l:LINES) {
            double ax=l.ax-cx,ay=l.ay-cy,az=l.az-cz,bx=l.bx-cx,by=l.by-cy,bz=l.bz-cz;
            Vec3d dir=new Vec3d(bx-ax,by-ay,bz-az),side=dir.crossProduct(new Vec3d(-(ax+bx)/2,-(ay+by)/2,-(az+bz)/2)).normalize().scale(l.width/2);
            float f=l.age/l.life,a0=Math.max(0,l.from[3]-f),a1=Math.max(0,l.to[3]-f);
            b.pos(ax-side.x,ay-side.y,az-side.z).color(l.from[0],l.from[1],l.from[2],a0).endVertex();
            b.pos(ax+side.x,ay+side.y,az+side.z).color(l.from[0],l.from[1],l.from[2],a0).endVertex();
            b.pos(bx+side.x,by+side.y,bz+side.z).color(l.to[0],l.to[1],l.to[2],a1).endVertex();
            b.pos(bx-side.x,by-side.y,bz-side.z).color(l.to[0],l.to[1],l.to[2],a1).endVertex();
        }
        Tessellator.getInstance().draw();
        enableTexture2D();shadeModel(GL11.GL_FLAT);
    }
}

package com.electrifiedded.archaiclib.modern.client;

import com.google.gson.*;
import java.io.*;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * The particle systems of XNA games built on Microsoft's "Particles 3D" sample, with the arithmetic of its vertex
 * shader: a particle is a start, a velocity and random numbers, everything else follows from its age. Settings are read
 * from a JSON object of kinds: texture, max, life, chaos (DurationRandomness), push (EmitterVelocitySensitivity),
 * gravity, end (EndVelocity), low, high (colours 0-255), spin, from, to (sizes), blend.
 * Positions are in blocks, velocities and sizes in units of the game.
 */
@SideOnly(Side.CLIENT)
public final class XnaParticles {
    private XnaParticles() {}

    /** One system, on its own blend state and texture. */
    public static final class Kind {
        private final ResourceLocation texture;
        private final int max,source,target;
        private final boolean lit;
        private final float life,chaos,push,end,unit;
        private final float[] gravity,low,high,spin,from,to;
        /** Tints that addTinted chooses from. */
        private final float[][] palette;
        private int count;
        private double[] place=new double[0];
        /** velocity 3, born, random 4, mode, light. */
        private float[] data=new float[0];

        private Kind(JsonObject o,float unit,float[][] palette) {
            Gson g=new Gson();
            this.unit=unit;this.palette=palette;
            texture=new ResourceLocation(o.get("texture").getAsString());
            max=Math.min(24000,o.get("max").getAsInt());
            life=o.get("life").getAsFloat();chaos=o.get("chaos").getAsFloat();
            push=o.get("push").getAsFloat();end=o.get("end").getAsFloat();
            gravity=g.fromJson(o.get("gravity"),float[].class);
            low=g.fromJson(o.get("low"),float[].class);high=g.fromJson(o.get("high"),float[].class);
            for(int i=0;i<4;i++) {low[i]/=255;high[i]/=255;}
            spin=g.fromJson(o.get("spin"),float[].class);from=g.fromJson(o.get("from"),float[].class);to=g.fromJson(o.get("to"),float[].class);
            String blend=o.get("blend").getAsString();
            lit=!blend.equals("Additive");
            source=blend.equals("AlphaBlend")?GL11.GL_ONE:GL11.GL_SRC_ALPHA;
            target=lit?GL11.GL_ONE_MINUS_SRC_ALPHA:GL11.GL_ONE;
        }

        /** AddParticle: colour, size and spin by chance. */
        public void add(double x,double y,double z,double vx,double vy,double vz) {
            add(0,x,y,z,vx,vy,vz,RANDOM.nextFloat(),RANDOM.nextFloat(),RANDOM.nextFloat(),RANDOM.nextFloat());
        }
        /** AddParticle3: a tint of the palette. */
        public void addTinted(double x,double y,double z,double vx,double vy,double vz,int tint) {
            add(1,x,y,z,vx,vy,vz,RANDOM.nextFloat(),RANDOM.nextFloat(),RANDOM.nextFloat(),tint);
        }
        /** AddParticle2 for trails: size 0-254 and a tint of the palette. */
        public void addTrail(double x,double y,double z,double vx,double vy,double vz,int size,int tint) {
            add(2,x,y,z,vx,vy,vz,RANDOM.nextFloat(),RANDOM.nextFloat(),(size+1)/255f,tint);
        }
        /** AddParticle2 for smoke: size and opacity 0-254. */
        public void addSmoke(double x,double y,double z,double vx,double vy,double vz,int size,int alpha) {
            add(3,x,y,z,vx,vy,vz,RANDOM.nextFloat(),RANDOM.nextFloat(),(size+1)/255f,(alpha+1)/255f);
        }
        /** AddParticle5: size and colour, 0-255 each. */
        public void addColoured(double x,double y,double z,double vx,double vy,double vz,int size,int r,int g,int b) {
            add(4,x,y,z,vx,vy,vz,size/255f,r/255f,g/255f,b/255f);
        }
        private void add(int mode,double x,double y,double z,double vx,double vy,double vz,float a,float b,float c,float d) {
            if(!ready() || count>=max>>Minecraft.getMinecraft().gameSettings.particleSetting)return;
            if(count*3>=place.length) {
                int room=Math.max(256,Math.min(max,count*2));
                place=Arrays.copyOf(place,room*3);data=Arrays.copyOf(data,room*WIDTH);
            }
            int p=count*3,i=count++*WIDTH;
            place[p]=x;place[p+1]=y;place[p+2]=z;
            data[i]=(float)vx*push;data[i+1]=(float)vy*push;data[i+2]=(float)vz*push;data[i+3]=0;
            data[i+4]=a;data[i+5]=b;data[i+6]=c;data[i+7]=d;data[i+8]=mode;data[i+9]=lit?light(x,y,z):1;
        }
    }
    private static final int WIDTH=10;
    private static final Random RANDOM=new Random();
    private static final List<Kind> KINDS=new ArrayList<>();
    private static final FloatBuffer MATRIX=BufferUtils.createFloatBuffer(16);
    private static World world;
    private static long last;
    private static boolean listening;
    private static BlockPos lightAt;
    private static float lightThere;
    private static long lightTime;

    /** @param unit blocks for one unit of the game; @param palette r g b of the tints, may be null */
    public static Map<String,Kind> load(ResourceLocation id,float unit,float[][] palette) {
        Map<String,Kind> out=new HashMap<>();
        String path="/assets/"+id.getNamespace()+"/"+id.getPath();
        try(InputStream in=XnaParticles.class.getResourceAsStream(path)) {
            if(in==null)throw new FileNotFoundException(path);
            for(Map.Entry<String,JsonElement> e:new JsonParser().parse(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                out.put(e.getKey(),new Kind(e.getValue().getAsJsonObject(),unit,palette));
        } catch(IOException e) {throw new UncheckedIOException(e);}
        KINDS.addAll(out.values());
        return out;
    }

    private static boolean ready() {
        if(!listening) {listening=true;MinecraftForge.EVENT_BUS.register(XnaParticles.class);}
        World now=Minecraft.getMinecraft().world;
        if(now!=world) {clear();world=now;}
        return now!=null;
    }
    public static void clear() {for(Kind k:KINDS)k.count=0;lightAt=null;}

    /** Brightness 0-1 of a place, as the terrain there has it; for effects that are drawn without the lightmap. */
    public static float light(double x,double y,double z) {
        World w=Minecraft.getMinecraft().world;
        BlockPos p=new BlockPos(x,y,z);
        long now=w.getTotalWorldTime();
        if(p.equals(lightAt) && now==lightTime)return lightThere;
        lightAt=p;lightTime=now;
        if(!w.isBlockLoaded(p))return lightThere=1;
        int l=w.getCombinedLight(p,0);
        float v=Math.max((l>>20&15)/15f*w.getSunBrightness(1),(l>>4&15)/15f);
        return lightThere=Math.min(1,.06f+.94f*v*(.4f+.6f*v)+Minecraft.getMinecraft().gameSettings.gammaSetting*.1f);
    }

    /** After the Horror shader, which paints its sky and fog over whatever leaves no depth. */
    @SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST) public static void draw(RenderWorldLastEvent event) {
        if(!ready())return;
        Minecraft mc=Minecraft.getMinecraft();
        long now=System.nanoTime();
        float passed=mc.isGamePaused()?0:Math.min(.1f,(now-last)/1e9f);
        last=now;
        int total=0;
        for(Kind k:KINDS)total+=k.count;
        Entity eye=mc.getRenderViewEntity();
        if(total==0 || eye==null)return;
        float t=event.getPartialTicks();
        double cx=eye.lastTickPosX+(eye.posX-eye.lastTickPosX)*t,cy=eye.lastTickPosY+(eye.posY-eye.lastTickPosY)*t,
            cz=eye.lastTickPosZ+(eye.posZ-eye.lastTickPosZ)*t;
        MATRIX.clear();
        GlStateManager.getFloat(GL11.GL_MODELVIEW_MATRIX,MATRIX);
        float rx=MATRIX.get(0),ry=MATRIX.get(4),rz=MATRIX.get(8),ux=MATRIX.get(1),uy=MATRIX.get(5),uz=MATRIX.get(9);
        GlStateManager.disableLighting();GlStateManager.disableCull();GlStateManager.depthMask(false);
        GlStateManager.enableBlend();GlStateManager.disableAlpha();GlStateManager.enableTexture2D();
        GlStateManager.color(1,1,1,1);
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        for(Kind k:KINDS) {
            if(k.count==0)continue;
            smooth(k.texture);
            GlStateManager.blendFunc(k.source,k.target);
            b.begin(7,DefaultVertexFormats.POSITION_TEX_COLOR);
            float[] d=k.data;
            for(int n=k.count-1;n>=0;n--) {
                int i=n*WIDTH,p=n*3,mode=(int)d[i+8];
                float age=d[i+3]+=passed;
                if(mode<2 || mode==3)age*=1+d[i+4]*k.chaos;
                float at=age/k.life;
                if(at>=1) {
                    int e=--k.count;
                    System.arraycopy(d,e*WIDTH,d,i,WIDTH);System.arraycopy(k.place,e*3,k.place,p,3);
                    continue;
                }
                // speed goes from its start to start*end over the life
                float way=(at+(k.end-1)*at*at/2)*k.life,fade=(1-at*at)*(1-at*at);
                double x=k.place[p]-cx+(d[i]*way+k.gravity[0]*age*at)*k.unit;
                double y=k.place[p+1]-cy+(d[i+1]*way+k.gravity[1]*age*at)*k.unit;
                double z=k.place[p+2]-cz+(d[i+2]*way+k.gravity[2]*age*at)*k.unit;
                float size=k.from[0],r,g,bl,a,turn=0,f5=d[i+5],f6=d[i+6],f7=d[i+7];
                switch(mode) {
                    case 0,3 -> {
                        size=mix(mix(k.from[0],k.from[1],f5),mix(k.to[0],k.to[1],f5),at);
                        float f=d[i+4];
                        r=mix(k.low[0],k.high[0],f);g=mix(k.low[1],k.high[1],f);bl=mix(k.low[2],k.high[2],f);
                        a=mix(k.low[3],k.high[3],f)*fade;
                        if(mode==3) {size*=f6;a*=f7;}
                        turn=mix(k.spin[0],k.spin[1],f5)*age;
                    }
                    case 1 -> {
                        size=mix(mix(k.from[0],k.from[1],f5),mix(k.to[0],k.to[1],f5),at);
                        float[] c=k.palette[(int)f7%k.palette.length];
                        r=c[0]*mix(k.low[0],k.high[0],f6);g=c[1]*mix(k.low[1],k.high[1],f6);bl=c[2]*mix(k.low[2],k.high[2],f6);
                        a=mix(k.low[3],k.high[3],f6)*fade;
                    }
                    case 2 -> {
                        size=mix(k.from[0],k.to[1],at)*f6*4.5f;
                        float[] c=k.palette[(int)f7%k.palette.length];
                        float f=.6f+.17f*f5;
                        r=c[0]*f;g=c[1]*f;bl=c[2]*f;a=(.6f+.3f*f5)*fade;
                    }
                    default -> {
                        size=mix(k.from[0],k.to[1],at)*2*d[i+4];
                        float f=1-.5f*at;
                        r=f5*f;g=f6*f;bl=f7*f;a=fade;
                    }
                }
                float light=d[i+9],half=size*k.unit/2;
                int cr=tone(r*light),cg=tone(g*light),cb=tone(bl*light),ca=tone(a);
                float cos=half,sin=0;
                if(turn!=0) {cos=MathHelper.cos(turn)*half;sin=MathHelper.sin(turn)*half;}
                // corners: (-1,-1) (1,-1) (1,1) (-1,1) turned by the spin
                double ax=rx*cos+ux*sin,ay=ry*cos+uy*sin,az=rz*cos+uz*sin,bx=ux*cos-rx*sin,by=uy*cos-ry*sin,bz=uz*cos-rz*sin;
                b.pos(x-ax-bx,y-ay-by,z-az-bz).tex(0,1).color(cr,cg,cb,ca).endVertex();
                b.pos(x+ax-bx,y+ay-by,z+az-bz).tex(1,1).color(cr,cg,cb,ca).endVertex();
                b.pos(x+ax+bx,y+ay+by,z+az+bz).tex(1,0).color(cr,cg,cb,ca).endVertex();
                b.pos(x-ax+bx,y-ay+by,z-az+bz).tex(0,0).color(cr,cg,cb,ca).endVertex();
            }
            Tessellator.getInstance().draw();
        }
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.disableBlend();GlStateManager.enableAlpha();GlStateManager.depthMask(true);GlStateManager.enableCull();
        GlStateManager.color(1,1,1,1);
    }
    /** Binds a texture with the linear filter that XNA has. */
    static void smooth(ResourceLocation texture) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
    }
    private static float mix(float a,float b,float t) {return a+(b-a)*t;}
    private static int tone(float v) {return v<=0?0:v>=1?255:(int)(v*255);}
}

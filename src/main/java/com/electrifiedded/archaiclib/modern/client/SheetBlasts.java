package com.electrifiedded.archaiclib.modern.client;

import java.util.*;
import java.util.function.IntConsumer;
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
import org.lwjgl.opengl.GL11;

/** Explosions filmed frame by frame on a sheet, on squares that face the camera. The sheet has premultiplied alpha. */
@SideOnly(Side.CLIENT)
public final class SheetBlasts {
    private SheetBlasts() {}
    /** Pixel rectangles x, y, width, height in the order they are shown. */
    public record Sheet(ResourceLocation texture,int width,int height,int[][] frames) {}

    private static final class Blast {
        Sheet sheet;double x,y,z;float wide,high,roll,fade,grow,rise,time,step;int frame;IntConsumer frames;
    }
    private static final List<Blast> BLASTS=new ArrayList<>();
    private static World world;
    private static long last;
    private static boolean listening;

    /**
     * @param wide width in blocks at the start
     * @param grow factor of the size per frame of 60 a second
     * @param step frames of 60 a second for each picture
     * @param rise blocks up per frame
     * @param frames told of each picture as it comes up; may be null
     */
    public static void play(Sheet sheet,double x,double y,double z,float wide,float high,float roll,float fade,float grow,float step,float rise,IntConsumer frames) {
        if(!listening) {listening=true;MinecraftForge.EVENT_BUS.register(SheetBlasts.class);}
        World now=Minecraft.getMinecraft().world;
        if(now!=world) {BLASTS.clear();world=now;}
        if(now==null)return;
        Blast b=new Blast();
        b.sheet=sheet;b.x=x;b.y=y;b.z=z;b.wide=wide;b.high=high;b.roll=roll;b.fade=fade;b.grow=grow;b.step=step;b.rise=rise;b.frames=frames;
        BLASTS.add(b);
        while(BLASTS.size()>64)BLASTS.remove(0);
    }

    /** After the Horror shader, which paints its sky and fog over whatever leaves no depth. */
    @SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.LOWEST) public static void draw(RenderWorldLastEvent event) {
        Minecraft mc=Minecraft.getMinecraft();
        long now=System.nanoTime();
        float passed=mc.isGamePaused()?0:Math.min(6,(now-last)*60e-9f);
        last=now;
        if(mc.world!=world)BLASTS.clear();
        Entity eye=mc.getRenderViewEntity();
        if(BLASTS.isEmpty() || eye==null)return;
        float t=event.getPartialTicks();
        double cx=eye.lastTickPosX+(eye.posX-eye.lastTickPosX)*t,cy=eye.lastTickPosY+(eye.posY-eye.lastTickPosY)*t,
            cz=eye.lastTickPosZ+(eye.posZ-eye.lastTickPosZ)*t;
        for(int i=BLASTS.size()-1;i>=0;i--) {
            Blast b=BLASTS.get(i);
            b.time+=passed;
            float f=(float)Math.pow(b.grow,passed);
            b.wide*=f;b.high*=f;b.y+=b.rise*passed;
            int to=(int)(b.time/b.step);
            while(b.frame<to && b.frame<b.sheet.frames.length)if(b.frames!=null)b.frames.accept(++b.frame);else b.frame++;
            if(b.frame>=b.sheet.frames.length)BLASTS.remove(i);
        }
        GlStateManager.disableLighting();GlStateManager.disableCull();GlStateManager.depthMask(false);
        GlStateManager.enableBlend();GlStateManager.disableAlpha();GlStateManager.blendFunc(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.color(1,1,1,1);
        float rx=ActiveRenderInfo.getRotationX(),rz=ActiveRenderInfo.getRotationZ(),ux=ActiveRenderInfo.getRotationYZ(),
            uy=ActiveRenderInfo.getRotationXZ(),uz=ActiveRenderInfo.getRotationXY();
        BufferBuilder out=Tessellator.getInstance().getBuffer();
        BLASTS.sort(Comparator.comparingDouble(b->-eye.getDistanceSq(b.x,b.y,b.z)));
        for(Blast b:BLASTS) {
            XnaParticles.smooth(b.sheet.texture);
            int[] r=b.sheet.frames[b.frame];
            double u=r[0]/(double)b.sheet.width,v=r[1]/(double)b.sheet.height,u2=u+r[2]/(double)b.sheet.width,v2=v+r[3]/(double)b.sheet.height;
            float shade=Math.min(1,b.fade),cos=MathHelper.cos(b.roll)/2,sin=MathHelper.sin(b.roll)/2;
            double x=b.x-cx,y=b.y-cy,z=b.z-cz;
            out.begin(7,DefaultVertexFormats.POSITION_TEX_COLOR);
            for(int c=0;c<4;c++) {
                float px=c==1 || c==2?b.wide:-b.wide,py=c>1?b.high:-b.high,s=px*cos-py*sin,h=px*sin+py*cos;
                out.pos(x+rx*s+ux*h,y+uy*h,z+rz*s+uz*h).tex(px>0?u2:u,py>0?v:v2).color(shade,shade,shade,shade).endVertex();
            }
            Tessellator.getInstance().draw();
        }
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.disableBlend();GlStateManager.enableAlpha();GlStateManager.depthMask(true);GlStateManager.enableCull();
    }
}

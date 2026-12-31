package com.electrifiedded.archaiclib.modern.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.opengl.GL11;

/** Blood and dirt on the lens: pictures in screen space that fade and may run down. Also a shake of the camera. */
@SideOnly(Side.CLIENT)
public final class ScreenSplats {
    private ScreenSplats() {}
    private static final class Splat {ResourceLocation texture;float[] uv;float x,y,wide,high,turn,fade,loss,drift;boolean whole;}
    private static final ArrayDeque<Splat> SPLATS=new ArrayDeque<>();
    private static final Random RANDOM=new Random();
    private static World world;
    private static long last;
    private static boolean listening;
    private static float shake;

    private static void listen() {
        if(!listening) {listening=true;MinecraftForge.EVENT_BUS.register(ScreenSplats.class);}
        World now=Minecraft.getMinecraft().world;
        if(now!=world) {SPLATS.clear();shake=0;world=now;}
    }
    /**
     * @param x y middle on the screen, -1 to 1, up is positive
     * @param wide high size where 2 is the whole screen
     * @param fade opacity at the start; above 1 it stays full for a while
     * @param loss of the opacity per second; @param drift of y per second
     */
    public static void add(ResourceLocation texture,float[] uv,float x,float y,float wide,float high,float turn,float fade,float loss,float drift,boolean premultiplied) {
        listen();
        Splat s=new Splat();
        s.texture=texture;s.uv=uv;s.x=x;s.y=y;s.wide=wide;s.high=high;s.turn=turn;s.fade=fade;s.loss=loss;s.drift=drift;s.whole=premultiplied;
        SPLATS.add(s);
        while(SPLATS.size()>50)SPLATS.poll();
    }
    /** Shakes the view for this many frames of 60 a second, less and less. */
    public static void shake(float frames) {listen();shake=Math.max(shake,frames);}

    @SubscribeEvent public static void camera(net.minecraftforge.client.event.EntityViewRenderEvent.CameraSetup e) {
        if(shake<=0)return;
        float s=Math.min(1,shake/60)*1.6f;
        e.setPitch(e.getPitch()+(RANDOM.nextFloat()-.5f)*s);e.setYaw(e.getYaw()+(RANDOM.nextFloat()-.5f)*s);e.setRoll(e.getRoll()+(RANDOM.nextFloat()-.5f)*s);
    }
    @SubscribeEvent public static void draw(RenderGameOverlayEvent.Pre e) {
        if(e.getType()!=RenderGameOverlayEvent.ElementType.ALL)return;
        listen();
        long now=System.nanoTime();
        Minecraft mc=Minecraft.getMinecraft();
        float passed=mc.isGamePaused()?0:Math.min(.1f,(now-last)/1e9f);
        last=now;
        if(shake>0)shake-=passed*60;
        if(SPLATS.isEmpty())return;
        ScaledResolution r=e.getResolution();
        double w=r.getScaledWidth_double()/2,h=r.getScaledHeight_double()/2;
        GlStateManager.disableDepth();GlStateManager.depthMask(false);GlStateManager.enableBlend();GlStateManager.disableAlpha();GlStateManager.disableCull();
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        for(Iterator<Splat> i=SPLATS.iterator();i.hasNext();) {
            Splat s=i.next();
            s.fade-=s.loss*passed;s.y+=s.drift*passed;
            if(s.fade<=0) {i.remove();continue;}
            float a=Math.min(1,s.fade),c=s.whole?a:1;
            XnaParticles.smooth(s.texture);
            GlStateManager.blendFunc(s.whole?GL11.GL_ONE:GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            b.begin(7,DefaultVertexFormats.POSITION_TEX_COLOR);
            double cos=Math.cos(s.turn)/2,sin=Math.sin(s.turn)/2;
            for(int k=0;k<4;k++) {
                int px=k==1 || k==2?1:-1,py=k>1?1:-1;
                double x=s.x+(px*cos-py*sin)*s.wide,y=s.y+(px*sin+py*cos)*s.high;
                b.pos(w+x*w,h-y*h,-90).tex(px>0?s.uv[2]:s.uv[0],py>0?s.uv[1]:s.uv[3]).color(c,c,c,a).endVertex();
            }
            Tessellator.getInstance().draw();
        }
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.enableAlpha();GlStateManager.depthMask(true);GlStateManager.enableDepth();GlStateManager.enableCull();GlStateManager.color(1,1,1,1);
    }
}

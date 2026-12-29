package com.electrifiedded.archaiclib.modern.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.entity.Entity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.*;

/** Spent cartridges that fly out of a gun, bounce, clink once and lie for a while. Client only. */
@SideOnly(Side.CLIENT)
public final class ShellCasings {
    private static final int LIMIT=80,LIFE=300;
    private static final List<Shell> SHELLS=new ArrayList<>();
    private static final Random RANDOM=new Random();
    private static World world;
    private static boolean ready;

    private static final class Shell {
        ResourceLocation model,texture;
        SoundEvent sound;
        float scale,yaw,roll,spinYaw,spinRoll,delay;
        double x,y,z,px,py,pz,vx,vy,vz;
        int age;
        boolean rang;
    }

    public static void init() {
        if(ready)return;
        ready=true;
        MinecraftForge.EVENT_BUS.register(ShellCasings.class);
    }

    /**
     * Throws one casing to the right of the player's view.
     *
     * @param scale blocks for one unit of the model
     * @param delay ticks until it leaves the gun
     */
    public static void eject(ResourceLocation model,ResourceLocation texture,float scale,SoundEvent sound,int delay) {
        init();
        Minecraft mc=Minecraft.getMinecraft();
        Entity p=mc.player;
        if(p==null)return;
        if(mc.world!=world) {SHELLS.clear();world=mc.world;}
        if(SHELLS.size()>=LIMIT)SHELLS.remove(0);
        Vec3d look=p.getLook(1),right=look.crossProduct(new Vec3d(0,1,0)).normalize(),up=right.crossProduct(look);
        Vec3d at=p.getPositionEyes(1).add(look.scale(0.55)).add(right.scale(0.17)).add(up.scale(-0.13));
        Vec3d v=right.scale(0.11+RANDOM.nextFloat()*0.06).add(up.scale(0.1+RANDOM.nextFloat()*0.05)).add(look.scale(RANDOM.nextGaussian()*0.02));
        Shell s=new Shell();
        s.model=model;s.texture=texture;s.sound=sound;s.scale=scale;s.delay=delay;
        s.x=s.px=at.x;s.y=s.py=at.y;s.z=s.pz=at.z;
        s.vx=v.x+p.motionX;s.vy=v.y;s.vz=v.z+p.motionZ;
        s.yaw=-p.rotationYaw-90+RANDOM.nextInt(40)-20;
        s.spinYaw=RANDOM.nextInt(60)-30;s.spinRoll=20+RANDOM.nextInt(40);
        SHELLS.add(s);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || SHELLS.isEmpty())return;
        Minecraft mc=Minecraft.getMinecraft();
        if(mc.world!=world) {SHELLS.clear();return;}
        if(mc.isGamePaused())return;
        for(Iterator<Shell> i=SHELLS.iterator();i.hasNext();) {
            Shell s=i.next();
            s.px=s.x;s.py=s.y;s.pz=s.z;
            if(s.delay>0) {s.delay--;continue;}
            if(++s.age>LIFE) {i.remove();continue;}
            if(s.vx==0 && s.vy==0 && s.vz==0)continue;
            s.vy-=0.035;
            Vec3d from=new Vec3d(s.x,s.y,s.z),to=from.add(s.vx,s.vy,s.vz);
            RayTraceResult hit=world.rayTraceBlocks(from,to,false,true,false);
            if(hit==null) {
                s.x=to.x;s.y=to.y;s.z=to.z;
                s.yaw+=s.spinYaw;s.roll+=s.spinRoll;
                continue;
            }
            EnumFacing side=hit.sideHit;
            s.x=hit.hitVec.x+side.getXOffset()*0.02;s.y=hit.hitVec.y+side.getYOffset()*0.02;s.z=hit.hitVec.z+side.getZOffset()*0.02;
            if(!s.rang && s.sound!=null) {
                s.rang=true;
                world.playSound(s.x,s.y,s.z,s.sound,SoundCategory.PLAYERS,0.5f+RANDOM.nextFloat()*0.4f,0.9f+RANDOM.nextFloat()*0.2f,false);
            }
            if(side.getAxis()==EnumFacing.Axis.X)s.vx*=-0.4; else if(side.getAxis()==EnumFacing.Axis.Z)s.vz*=-0.4; else s.vy*=-0.35;
            s.vx*=0.6;s.vz*=0.6;s.spinYaw*=0.5f;s.spinRoll*=0.5f;
            if(side==EnumFacing.UP && s.vy<0.04) {s.vx=s.vy=s.vz=0;s.roll=0;}
        }
    }

    @SubscribeEvent public static void render(RenderWorldLastEvent e) {
        Minecraft mc=Minecraft.getMinecraft();
        Entity view=mc.getRenderViewEntity();
        if(SHELLS.isEmpty() || view==null || mc.world!=world)return;
        float t=e.getPartialTicks();
        double cx=view.lastTickPosX+(view.posX-view.lastTickPosX)*t,cy=view.lastTickPosY+(view.posY-view.lastTickPosY)*t,
                cz=view.lastTickPosZ+(view.posZ-view.lastTickPosZ)*t;
        mc.entityRenderer.enableLightmap();
        RenderHelper.enableStandardItemLighting();
        GlStateManager.enableRescaleNormal();
        for(Shell s:SHELLS) {
            if(s.delay>0)continue;
            int light=world.getCombinedLight(new BlockPos(s.x,s.y,s.z),0);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,light&0xFFFF,light>>>16);
            GlStateManager.pushMatrix();
            GlStateManager.translate(s.px+(s.x-s.px)*t-cx,s.py+(s.y-s.py)*t-cy,s.pz+(s.z-s.pz)*t-cz);
            GlStateManager.rotate(s.yaw,0,1,0);
            GlStateManager.rotate(s.roll,1,0,0);
            GlStateManager.scale(s.scale,s.scale,s.scale);
            mc.getTextureManager().bindTexture(s.texture);
            BakedSkinRenderer.draw(s.model,0);
            GlStateManager.popMatrix();
        }
        GlStateManager.disableRescaleNormal();
        RenderHelper.disableStandardItemLighting();
        mc.entityRenderer.disableLightmap();
    }
}

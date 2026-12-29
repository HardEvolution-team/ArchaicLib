package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.weapon.EntityRocket;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.*;

@SideOnly(Side.CLIENT)
public class RenderBakedRocket extends Render<EntityRocket> {
    public RenderBakedRocket(RenderManager m) {super(m);}

    @Override public void doRender(EntityRocket e,double x,double y,double z,float yaw,float partial) {
        if(e.model==null)return;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x,y,z);
        // a throwable keeps yaw = atan2(motionX, motionZ) and pitch upwards
        GlStateManager.rotate(e.prevRotationYaw+(e.rotationYaw-e.prevRotationYaw)*partial-90,0,1,0);
        GlStateManager.rotate(e.prevRotationPitch+(e.rotationPitch-e.prevRotationPitch)*partial,0,0,1);
        GlStateManager.scale(e.scale,e.scale,e.scale);
        GlStateManager.enableRescaleNormal();
        GlStateManager.disableCull();
        bindEntityTexture(e);
        BakedSkinRenderer.draw(e.model,0);
        GlStateManager.enableCull();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.doRender(e,x,y,z,yaw,partial);
    }
    @Override protected ResourceLocation getEntityTexture(EntityRocket e) {return e.texture;}
}

package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.entity.BakedChaser;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.*;

@SideOnly(Side.CLIENT)
public class RenderBakedChaser extends Render<BakedChaser> {
    public RenderBakedChaser(RenderManager m) {super(m);shadowSize=0.6f;}

    @Override public void doRender(BakedChaser e,double x,double y,double z,float yaw,float partial) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x,y,z);
        GlStateManager.rotate(-(e.prevRenderYawOffset+net.minecraft.util.math.MathHelper.wrapDegrees(e.renderYawOffset-e.prevRenderYawOffset)*partial),0,1,0);
        float s=e.modelScale();
        GlStateManager.scale(s,s,s);
        GlStateManager.enableRescaleNormal();
        GlStateManager.disableCull();
        boolean hurt=e.hurtTime>0;
        if(hurt)GlStateManager.color(1,0.5f,0.5f,1);
        bindEntityTexture(e);
        BakedSkinRenderer.draw(e.model(),e.frame(partial)&~1);
        GlStateManager.color(1,1,1,1);
        GlStateManager.enableCull();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        super.doRender(e,x,y,z,yaw,partial);
    }
    @Override protected ResourceLocation getEntityTexture(BakedChaser e) {return e.texture();}
}

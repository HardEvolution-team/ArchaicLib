package com.electrifiedded.archaiclib.modern.client;

import java.nio.FloatBuffer;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Muzzle flash of XNA shooters: a flat mesh along the barrel (+x) seen from the side, or a star of planes seen down the
 * barrel, each with a random tile of an atlas of light on black.
 */
@SideOnly(Side.CLIENT)
public final class MuzzleFlash {
    /** A mesh, its atlas and the tiles of it. */
    public static final class Sheet {
        final ResourceLocation mesh,texture;
        final int columns,rows,group;
        public Sheet(ResourceLocation mesh,ResourceLocation texture,int columns,int rows,int group) {
            this.mesh=mesh;this.texture=texture;this.columns=columns;this.rows=rows;this.group=group;
        }
    }

    private static final FloatBuffer MATRIX=BufferUtils.createFloatBuffer(16);

    /**
     * The GL origin is the muzzle and +x leaves the barrel; the camera is at the eye space origin. Picks the side or
     * the front flash as the angle of view asks for. Times are in milliseconds, scales are in model units.
     *
     * @param set which group of tiles (guns with their own colour)
     */
    public static void draw(Sheet side,Sheet front,long sinceShot,int set,float sideScale,float frontScale) {
        if(sinceShot<0 || sinceShot>=85)return;
        GlStateManager.getFloat(GL11.GL_MODELVIEW_MATRIX,MATRIX);
        float x=MATRIX.get(12),y=MATRIX.get(13),z=MATRIX.get(14),ax=MATRIX.get(0),ay=MATRIX.get(1),az=MATRIX.get(2);
        double along=Math.abs(x*ax+y*ay+z*az)/Math.sqrt((x*x+y*y+z*z)*(ax*ax+ay*ay+az*az));
        boolean fromSide=along<=0.8;
        if(fromSide && sinceShot>=50)return;
        Sheet s=fromSide?side:front;
        // the same shot keeps its tile and size over the frames it is seen
        Random r=new Random((Minecraft.getSystemTime()-sinceShot)/20);
        r.nextInt();
        int tile=set*s.group+r.nextInt(s.group);
        float scale=(fromSide?sideScale:frontScale)*(0.8f+0.4f*r.nextFloat())*(1+sinceShot*0.002f);

        float light=OpenGlHelper.lastBrightnessX,sky=OpenGlHelper.lastBrightnessY;
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,240,240);
        GlStateManager.pushMatrix();
        if(!fromSide)GlStateManager.rotate(r.nextFloat()*360,1,0,0);
        GlStateManager.scale(scale,scale,scale);
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_ONE,GL11.GL_ONE); // light only: the black of the atlas adds nothing
        GlStateManager.disableAlpha();
        Minecraft.getMinecraft().getTextureManager().bindTexture(s.texture);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate((tile%s.columns)/(float)s.columns,(tile/s.columns)/(float)s.rows,0);
        GlStateManager.scale(1f/s.columns,1f/s.rows,1);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        BakedSkinRenderer.draw(s.mesh,0);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.enableAlpha();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,light,sky);
    }
}

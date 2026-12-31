package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.renderer.OpenGlHelper;
import static net.minecraft.client.renderer.GlStateManager.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL11.glGetInteger;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;

/** Restore both the driver and Minecraft's cached state after a world or equipment pass. */
public final class RenderScope implements AutoCloseable {
    private final int active=glGetInteger(GL13.GL_ACTIVE_TEXTURE), face=glGetInteger(GL_CULL_FACE_MODE),
        shade=glGetInteger(GL_SHADE_MODEL),alphaFunc=glGetInteger(GL_ALPHA_TEST_FUNC),
        src=glGetInteger(GL14.GL_BLEND_SRC_RGB),dst=glGetInteger(GL14.GL_BLEND_DST_RGB),
        srcA=glGetInteger(GL14.GL_BLEND_SRC_ALPHA),dstA=glGetInteger(GL14.GL_BLEND_DST_ALPHA);
    private final float ref=glGetFloat(GL_ALPHA_TEST_REF);
    private final boolean lighting=glIsEnabled(GL_LIGHTING),cull=glIsEnabled(GL_CULL_FACE),
        fog=glIsEnabled(GL_FOG),alpha=glIsEnabled(GL_ALPHA_TEST),blend=glIsEnabled(GL_BLEND),
        depth=glIsEnabled(GL_DEPTH_TEST),write=glGetBoolean(GL_DEPTH_WRITEMASK),
        rescale=glIsEnabled(org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL);
    private final boolean lightmap,textured;
    private final int texture;
    public RenderScope(boolean unlit) {
        glPushAttrib(GL_CURRENT_BIT);
        setActiveTexture(OpenGlHelper.lightmapTexUnit);
        lightmap=glIsEnabled(GL_TEXTURE_2D);
        if(unlit)disableTexture2D();
        setActiveTexture(OpenGlHelper.defaultTexUnit);
        textured=glIsEnabled(GL_TEXTURE_2D);texture=glGetInteger(GL_TEXTURE_BINDING_2D);
        enableTexture2D();disableLighting();resetColor();color(1,1,1,1);
    }
    @Override public void close() {
        setActiveTexture(OpenGlHelper.defaultTexUnit);
        bindTexture(texture);if(textured)enableTexture2D();else disableTexture2D();
        setActiveTexture(OpenGlHelper.lightmapTexUnit);
        if(lightmap)enableTexture2D();else disableTexture2D();
        setActiveTexture(active);
        if(lighting)enableLighting();else disableLighting();
        if(rescale)enableRescaleNormal();else disableRescaleNormal();
        if(cull)enableCull();else disableCull();
        cullFace(face==GL_FRONT?CullFace.FRONT:face==GL_BACK?CullFace.BACK:CullFace.FRONT_AND_BACK);
        if(fog)enableFog();else disableFog();
        if(alpha)enableAlpha();else disableAlpha();
        alphaFunc(alphaFunc,ref);
        if(blend)enableBlend();else disableBlend();
        tryBlendFuncSeparate(src,dst,srcA,dstA);
        if(depth)enableDepth();else disableDepth();depthMask(write);shadeModel(shade);
        glPopAttrib();resetColor();
    }
}

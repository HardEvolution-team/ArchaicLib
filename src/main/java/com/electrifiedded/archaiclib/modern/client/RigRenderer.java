package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.haev.client.shader.*;
import com.electrifiedded.archaiclib.modern.model.UnityRig;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.opengl.*;

/**
 * Draws a UnityRig with the lighting of Unity's Standard shader (shaders/unity_standard, taken from the GLSL that
 * Unity compiled): flat ambient, one sun, one point light, emission, fog. The light map of the game scales ambient
 * and sun. Under a shader pack or Horror the plain pipeline is used, so those can light the model themselves.
 */
@SideOnly(Side.CLIENT)
public final class RigRenderer {
    private static final ShaderProgram STANDARD=new ShaderProgram("unity_standard");
    private static final Map<String,ResourceLocation> TEXTURES=new HashMap<>();
    private static boolean loaded;
    private static float[] skinned;

    /** RGB of the flat ambient and of the sun, the direction towards the sun in view space. */
    public static final class Light {
        public final float[] ambient,sun,dir={0,1,0},point={0,0,0},pointColor={0,0,0};
        /** 0: no point light. */
        public float pointRange;
        /** World direction towards the sun (Minecraft axes). */
        private final double wx,wy,wz;
        public Light(float[] ambient,float[] sun,double x,double y,double z) {
            this.ambient=ambient;this.sun=sun;
            double l=Math.sqrt(x*x+y*y+z*z);wx=x/l;wy=y/l;wz=z/l;
        }
        /** Turns the sun into view space for a camera with this yaw and pitch (degrees). */
        public Light view(float yaw,float pitch) {
            double a=Math.toRadians(yaw+180),b=Math.toRadians(pitch);
            double x=wx*Math.cos(a)+wz*Math.sin(a),z=-wx*Math.sin(a)+wz*Math.cos(a);
            dir[0]=(float)x;
            dir[1]=(float)(wy*Math.cos(b)-z*Math.sin(b));
            dir[2]=(float)(wy*Math.sin(b)+z*Math.cos(b));
            return this;
        }
        public Light fixed(float x,float y,float z) {dir[0]=x;dir[1]=y;dir[2]=z;return this;}
    }

    private static ResourceLocation texture(String s) {return TEXTURES.computeIfAbsent(s,ResourceLocation::new);}

    /**
     * Draws in the current matrix, which has to mirror one axis (Unity is left-handed).
     * r g b multiply the lit colour, for hurt entities
     */
    public static void draw(UnityRig rig,float[] pose,Light light,float r,float g,float b) {
        draw(rig,pose,light,r,g,b,null);
    }
    /** Per-instance equipment visibility without changing the shared rig or its pose. */
    public static void draw(UnityRig rig,float[] pose,Light light,float r,float g,float b,java.util.function.Predicate<UnityRig.Material> visible) {
        if(!loaded) {loaded=true;STANDARD.load();}
        boolean own=STANDARD.valid() && !HorrorPass.drawing() && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM)==0;
        skinned=rig.skin(pose,skinned);
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableCull();
        // A mirrored matrix turns Unity's clockwise fronts into clockwise ones on screen.
        GlStateManager.cullFace(GlStateManager.CullFace.FRONT);
        if(own) {
            STANDARD.bind();
            STANDARD.set1i("tex",0);
            STANDARD.set1i("lightmap",1);
            STANDARD.set3f("ambient",light.ambient);STANDARD.set3f("sun",light.sun);STANDARD.set3f("sunDir",light.dir);
            STANDARD.set3f("point",light.point);STANDARD.set3f("pointColor",light.pointColor);
            STANDARD.set1f("pointRange",light.pointRange);
            STANDARD.set3f("tint",r,g,b);
            STANDARD.set1i("fogMode",GL11.glIsEnabled(GL11.GL_FOG)?GL11.glGetInteger(GL11.GL_FOG_MODE):0);
        }
        try {
            for(int pass=0;pass<2;pass++)for(UnityRig.Part part:rig.parts) {
                UnityRig.Material m=part.material;
                if(m.mode>=UnityRig.BLEND!=(pass==1))continue;
                if(visible!=null && !visible.test(m))continue;
                if(pass==1) {
                    GlStateManager.enableBlend();GlStateManager.depthMask(false);
                    GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,m.mode==UnityRig.ADD?GL11.GL_ONE:GL11.GL_ONE_MINUS_SRC_ALPHA);
                }
                Minecraft.getMinecraft().getTextureManager().bindTexture(texture(m.texture));
                if(own) {
                    STANDARD.set4f("color",m.color[0],m.color[1],m.color[2],m.color[3]);
                    STANDARD.set3f("emission",m.emission);
                    STANDARD.set1f("cutoff",m.mode==UnityRig.CUTOUT?.5f:-1);
                } else if(m.mode>=UnityRig.BLEND)GlStateManager.color(Math.min(1,m.emission[0]),Math.min(1,m.emission[1]),Math.min(1,m.emission[2]),m.color[3]);
                else GlStateManager.color(m.color[0]*r,m.color[1]*g,m.color[2]*b,1);
                Tessellator t=Tessellator.getInstance();
                BufferBuilder buffer=t.getBuffer();
                buffer.begin(GL11.GL_TRIANGLES,DefaultVertexFormats.POSITION_TEX_NORMAL);
                for(int i:part.indices) {
                    int o=i*6;
                    buffer.pos(skinned[o],skinned[o+1],skinned[o+2]).tex(rig.u(i),rig.v(i)).normal(skinned[o+3],skinned[o+4],skinned[o+5]).endVertex();
                }
                t.draw();
            }
        } finally {
            if(own)ShaderProgram.unbind();
            GlStateManager.cullFace(GlStateManager.CullFace.BACK);
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.color(1,1,1,1);
            GlStateManager.disableRescaleNormal();
        }
    }
}

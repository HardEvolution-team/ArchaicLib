package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.model.SkinRig;
import java.nio.FloatBuffer;
import java.util.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.opengl.GL11;

/** Draws a SkinRig under the given skin matrices with the bound texture, skinning on the processor every call. */
@SideOnly(Side.CLIENT)
public final class SkinRigRenderer {
    private static final Map<SkinRig,float[]> SCRATCH=new HashMap<>();
    private static final FloatBuffer MATRIX=GLAllocation.createDirectFloatBuffer(16);

    public static void draw(SkinRig rig,float[] skin) {
        float[] p=SCRATCH.computeIfAbsent(rig,r->new float[r.vertices*6]);
        rig.vertices(skin,p);
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_TRIANGLES,DefaultVertexFormats.POSITION_TEX_NORMAL);
        for(int i:rig.triangles)
            b.pos(p[i*6],p[i*6+1],p[i*6+2]).tex(rig.data[i*12+6],rig.data[i*12+7]).normal(p[i*6+3],p[i*6+4],p[i*6+5]).endVertex();
        Tessellator.getInstance().draw();
    }

    /** Multiplies the model view with one 3x4 matrix of a pose or skin array (to hang a part on a bone). */
    public static void multiply(float[] matrices,int bone) {
        int m=bone*12;
        MATRIX.clear();
        for(int c=0;c<4;c++)
            MATRIX.put(matrices[m+c]).put(matrices[m+4+c]).put(matrices[m+8+c]).put(c==3?1:0);
        MATRIX.flip();
        GlStateManager.multMatrix(MATRIX);
    }
}

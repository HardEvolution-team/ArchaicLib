package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.model.BakedSkin;
import java.util.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.*;
import org.lwjgl.opengl.GL11;

/** Draws a BakedSkin with the bound texture. Each frame is skinned once into a display list, shared by all users. */
@SideOnly(Side.CLIENT)
public final class BakedSkinRenderer {
    private static final Map<BakedSkin,int[]> LISTS=new HashMap<>();

    public static void draw(ResourceLocation model,int frame) {
        BakedSkin m=BakedSkin.get(model);
        frame=m.frames==0?0:Math.floorMod(frame,m.frames);
        int[] lists=LISTS.computeIfAbsent(m,k->new int[Math.max(1,k.frames)]);
        if(lists[frame]==0)lists[frame]=compile(m,frame);
        GlStateManager.callList(lists[frame]);
    }
    private static int compile(BakedSkin m,int frame) {
        float[] p=new float[m.vertices*6];
        m.pose(frame,p);
        int list=GLAllocation.generateDisplayLists(1);
        GlStateManager.glNewList(list,GL11.GL_COMPILE);
        BufferBuilder b=Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_TRIANGLES,DefaultVertexFormats.POSITION_TEX_NORMAL);
        for(int i:m.triangles)
            b.pos(p[i*6],p[i*6+1],p[i*6+2]).tex(m.data[i*12+6],m.data[i*12+7]).normal(p[i*6+3],p[i*6+4],p[i*6+5]).endVertex();
        Tessellator.getInstance().draw();
        GlStateManager.glEndList();
        return list;
    }
}

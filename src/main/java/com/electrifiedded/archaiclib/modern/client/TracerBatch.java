package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import static net.minecraft.client.renderer.GlStateManager.*;

/** Camera-relative additive ribbons. Depth is tested but never written. */
public final class TracerBatch implements AutoCloseable {
    private final BufferBuilder buffer=Tessellator.getInstance().getBuffer();
    private final RenderScope state=new RenderScope(true);
    public TracerBatch() {
        shadeModel(GL11.GL_SMOOTH);
        disableLighting();disableTexture2D();disableAlpha();disableCull();enableBlend();depthMask(false);
        blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE);
        buffer.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_COLOR);
    }
    private void vertex(Vec3d v,int color,float opacity) {
        buffer.pos(v.x,v.y,v.z).color(color>>16&255,color>>8&255,color&255,Math.min(255,Math.max(0,(int)(opacity*255)))).endVertex();
    }
    public void strip(Vec3d a,Vec3d b,Vec3d width,int color,float from,float to) {
        vertex(a.subtract(width),color,from);vertex(b.subtract(width),color,to);
        vertex(b.add(width),color,to);vertex(a.add(width),color,from);
    }
    public void beam(Vec3d a,Vec3d b,double radius,int color,float intensity) {
        Vec3d normal=a.crossProduct(b).normalize().scale(radius);
        strip(a,b,normal.scale(4),color,intensity*.14f,intensity*.14f);
        strip(a,b,normal.scale(2),color,intensity*.42f,intensity*.42f);
        strip(a,b,normal,color,intensity,intensity);
        strip(a,b,normal.scale(.38),0xffffff,intensity,intensity);
    }
    public void flare(Vec3d at,double radius,int color,float intensity) {
        Vec3d right=at.crossProduct(new Vec3d(0,1,0)).normalize();
        if(right.lengthSquared()<.1) right=new Vec3d(1,0,0);
        Vec3d up=right.crossProduct(at).normalize();
        for(int i=0;i<8;i++) {
            double angle=i*Math.PI/4;
            Vec3d dir=right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3d side=right.scale(-Math.sin(angle)).add(up.scale(Math.cos(angle))).scale(radius*.09);
            strip(at,at.add(dir.scale(radius*(i%2==0?1:.5))),side,color,intensity,0);
        }
    }
    @Override public void close() {
        try {Tessellator.getInstance().draw();} finally {
            state.close();
        }
    }
}

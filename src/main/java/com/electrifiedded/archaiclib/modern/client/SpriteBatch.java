package com.electrifiedded.archaiclib.modern.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import static net.minecraft.client.renderer.GlStateManager.*;

/**
 * Unlit sprites, line renderers and trails like the ones of Unity. All points are relative to the camera (eye at zero),
 * colours are 0xAARRGGBB. One batch has one texture; null draws plain colour.
 */
public final class SpriteBatch implements AutoCloseable {
    private final BufferBuilder buffer=Tessellator.getInstance().getBuffer();
    private final RenderScope state=new RenderScope(true);
    private final Vec3d eye;
    private final boolean plain;
    public SpriteBatch(ResourceLocation texture,boolean additive) {this(texture,additive,Vec3d.ZERO);}
    /** @param eye where the viewer is in the space of the points: ribbons turn towards it */
    public SpriteBatch(ResourceLocation texture,boolean additive,Vec3d eye) {
        this.eye=eye;plain=texture==null;
        shadeModel(GL11.GL_SMOOTH);
        disableLighting();disableCull();enableBlend();depthMask(false);alphaFunc(GL11.GL_GREATER,.004f);
        tryBlendFuncSeparate(GL11.GL_SRC_ALPHA,additive?GL11.GL_ONE:GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ZERO);
        if(plain)disableTexture2D();else {enableTexture2D();Minecraft.getMinecraft().getTextureManager().bindTexture(texture);}
        buffer.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_COLOR);
    }
    public static int fade(int color,double alpha) {
        int a=(int)((color>>>24)*Math.max(0,Math.min(1,alpha)));return a<<24|color&0xffffff;
    }
    private void vertex(Vec3d v,double u,double w,int c) {
        buffer.pos(v.x,v.y,v.z).tex(u,w).color(c>>16&255,c>>8&255,c&255,c>>>24).endVertex();
    }
    /** A sprite that faces the camera. @param size full side @param turn radians */
    public void sprite(Vec3d at,double size,double turn,int color) {
        Vec3d look=at.subtract(eye);
        look=look.lengthSquared()<1e-9?new Vec3d(0,0,1):look.normalize();
        Vec3d right=look.crossProduct(new Vec3d(0,1,0));
        right=right.lengthSquared()<1e-6?new Vec3d(1,0,0):right.normalize();
        quad(at,right,right.crossProduct(look),size,turn,color);
    }
    /** One frame of a sprite sheet that stands upright on a point and turns around the vertical axis only, e.g. a flame. */
    public void standing(Vec3d foot,double width,double height,int frame,int columns,int rows,int color) {
        Vec3d look=foot.subtract(eye),r=new Vec3d(-look.z,0,look.x);
        r=r.lengthSquared()<1e-6?new Vec3d(width/2,0,0):r.normalize().scale(width/2);
        Vec3d top=foot.add(0,height,0);
        double u=(double)(frame%columns)/columns,w=(double)(frame/columns%rows)/rows,du=1d/columns,dw=1d/rows;
        vertex(foot.subtract(r),u,w+dw,color);vertex(foot.add(r),u+du,w+dw,color);vertex(top.add(r),u+du,w,color);vertex(top.subtract(r),u,w,color);
    }
    /** A sprite in the plane of two unit vectors. */
    public void quad(Vec3d at,Vec3d right,Vec3d up,double size,double turn,int color) {
        double c=Math.cos(turn)*size/2,s=Math.sin(turn)*size/2;
        Vec3d r=right.scale(c).add(up.scale(s)),u=up.scale(c).subtract(right.scale(s));
        vertex(at.subtract(r).subtract(u),0,1,color);vertex(at.add(r).subtract(u),1,1,color);
        vertex(at.add(r).add(u),1,0,color);vertex(at.subtract(r).add(u),0,0,color);
    }
    /** Flat line that faces the camera, with a colour and a width at each end. */
    public void line(Vec3d a,Vec3d b,double widthA,double widthB,int from,int to) {
        Vec3d d=b.subtract(a);
        if(d.lengthSquared()<1e-10)return;
        Vec3d na=side(a,d,widthA/2),nb=side(b,d,widthB/2);
        vertex(a.subtract(na),0,0,from);vertex(b.subtract(nb),1,0,to);vertex(b.add(nb),1,1,to);vertex(a.add(na),0,1,from);
    }
    private Vec3d side(Vec3d at,Vec3d along,double half) {
        Vec3d n=at.subtract(eye).crossProduct(along);
        if(n.lengthSquared()<1e-12)n=along.crossProduct(new Vec3d(0,1,0));
        return n.normalize().scale(half);
    }
    /** A long line in pieces: keeps its width right when one end is at the camera. */
    public void beam(Vec3d a,Vec3d b,double width,int from,int to) {
        double l=b.distanceTo(a);int n=(int)Math.max(1,Math.min(12,l/3));
        for(int i=0;i<n;i++) {
            double s=(double)i/n,e=(i+1d)/n;
            line(a.add(b.subtract(a).scale(s)),a.add(b.subtract(a).scale(e)),width,width,mix(from,to,s),mix(from,to,e));
        }
    }
    /** @param points from the oldest to the newest */
    public void trail(List<Vec3d> points,double tailWidth,double headWidth,int tail,int head) {
        int n=points.size()-1;
        for(int i=0;i<n;i++) {
            double s=(double)i/n,e=(i+1d)/n;
            line(points.get(i),points.get(i+1),tailWidth+(headWidth-tailWidth)*s,tailWidth+(headWidth-tailWidth)*e,mix(tail,head,s),mix(tail,head,e));
        }
    }
    /** Electric arc: a line with random kinks. */
    public void arc(Vec3d a,Vec3d b,double width,double kink,int color,java.util.Random r) {
        double l=b.distanceTo(a);int n=(int)Math.max(3,Math.min(24,l*2));Vec3d last=a;
        for(int i=1;i<=n;i++) {
            Vec3d next=a.add(b.subtract(a).scale((double)i/n));
            if(i<n)next=next.add((r.nextDouble()-.5)*kink,(r.nextDouble()-.5)*kink,(r.nextDouble()-.5)*kink);
            line(last,next,width,width,color,color);last=next;
        }
    }
    public static int mix(int a,int b,double t) {
        int o=0;
        for(int s=0;s<32;s+=8) {int x=a>>>s&255,y=b>>>s&255;o|=(int)Math.round(x+(y-x)*t)<<s;}
        return o;
    }
    @Override public void close() {
        try {Tessellator.getInstance().draw();} finally {alphaFunc(GL11.GL_GREATER,.1f);state.close();}
    }
}

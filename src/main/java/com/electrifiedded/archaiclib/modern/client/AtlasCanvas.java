package com.electrifiedded.archaiclib.modern.client;

import com.google.gson.JsonParser;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import static net.minecraft.client.renderer.GlStateManager.*;

/** Batched sprite and bitmap text pass with a resolution-independent design height. */
public final class AtlasCanvas implements AutoCloseable {
    public static final class Sheet {
        private final Map<String,int[]> rects=new HashMap<>();
        private final ResourceLocation texture;
        private final float size;
        public Sheet(String path,int size) {
            this.size=size;texture=new ResourceLocation(path+".png");
            try(var r=Minecraft.getMinecraft().getResourceManager().getResource(new ResourceLocation(path+".json"));
                var reader=new InputStreamReader(r.getInputStream(),java.nio.charset.StandardCharsets.UTF_8)) {
                for(var entry:new JsonParser().parse(reader).getAsJsonObject().entrySet()) {
                    var a=entry.getValue().getAsJsonArray();
                    rects.put(entry.getKey(),new int[]{a.get(0).getAsInt(),a.get(1).getAsInt(),a.get(2).getAsInt(),a.get(3).getAsInt()});
                }
            } catch(IOException ex) {throw new UncheckedIOException(ex);}
        }
    }
    private final Sheet sheet;
    private final RenderScope state;
    private final BufferBuilder buf=Tessellator.getInstance().getBuffer();
    public final float width,height,scale;
    private float shear,origin;
    public AtlasCanvas(Sheet sheet,int w,int h,float referenceHeight) {
        this.sheet=sheet;scale=Math.min(h/referenceHeight,w/(referenceHeight*4/3));width=w/scale;height=h/scale;
        state=new RenderScope(true);disableFog();disableDepth();depthMask(false);disableCull();disableAlpha();enableBlend();
        tryBlendFuncSeparate(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ZERO);
        Minecraft.getMinecraft().getTextureManager().bindTexture(sheet.texture);
        buf.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_COLOR);
    }
    public void skew(float pivotX,float slope) {origin=pivotX;shear=slope;}
    private void vertex(float x,float y,float u,float v,int color) {
        buf.pos(x*scale,(y+(x-origin)*shear)*scale,0).tex(u/sheet.size,v/sheet.size)
            .color(color>>16&255,color>>8&255,color&255,color>>>24).endVertex();
    }
    public void rect(float x,float y,float w,float h,int color) {sprite("white",x,y,w,h,color);}
    public void border(float x,float y,float w,float h,float line,int color) {
        rect(x,y,w,line,color);rect(x,y+h-line,w,line,color);
        rect(x,y+line,line,h-2*line,color);rect(x+w-line,y+line,line,h-2*line,color);
    }
    public void sprite(String key,float x,float y,float w,float h,int color) {
        int[] a=sheet.rects.get(key);if(a==null || w<=0 || h<=0)return;
        float u=a[0]+.5f,v=a[1]+.5f,r=u+a[2]-1,b=v+a[3]-1;
        vertex(x,y,u,v,color);vertex(x+w,y,r,v,color);vertex(x+w,y+h,r,b,color);vertex(x,y+h,u,b,color);
    }
    public void fit(String key,float x,float y,float w,float h,int color) {
        int[] a=sheet.rects.get(key);if(a==null)return;
        float f=Math.min(w/a[2],h/a[3]);sprite(key,x+(w-f*a[2])/2,y+(h-f*a[3])/2,f*a[2],f*a[3],color);
    }
    public void arc(float x,float y,float radius,float thickness,double start,double extent,int color) {
        int n=(int)Math.ceil(Math.abs(extent)*16);
        int[] a=sheet.rects.get("white");
        for(int i=0;i<n;i++)for(int j=0;j<4;j++) {
            double angle=start+extent*(i+(j==1||j==2?1:0))/n;
            float r=j<2?radius:radius-thickness;
            vertex(x+(float)Math.cos(angle)*r,y+(float)Math.sin(angle)*r,a[0]+1,a[1]+1,color);
        }
    }
    public void text(String s,float x,float y,float h,int color) {
        for(int i=0;i<s.length();i++) {
            int c=s.charAt(i);if(c!=32)sprite(Integer.toString(c),x,y,h*2/3,h,color);
            x+=h*.58f;
        }
    }
    public void center(String s,float x,float y,float h,int color) {text(s,x-s.length()*h*.29f,y,h,color);}
    public void right(String s,float x,float y,float h,int color) {text(s,x-s.length()*h*.58f,y,h,color);}
    @Override public void close() {try {Tessellator.getInstance().draw();} finally {state.close();}}
}

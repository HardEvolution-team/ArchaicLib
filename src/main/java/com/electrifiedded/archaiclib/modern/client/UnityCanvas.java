package com.electrifiedded.archaiclib.modern.client;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import static net.minecraft.client.renderer.GlStateManager.*;

/**
 * UI trees of a Unity prefab (tools/unity_ui.py) with the layout of UnityEngine.UI: anchors and pivots, sliced and filled
 * images, sliders, TextMeshPro alignment. A canvas in the world keeps its place, turn and scale: draw it with a
 * perspective matrix that looks along +z. The code of a mod finds nodes by path and changes their public fields.
 */
public final class UnityCanvas {
    private record Sprite(float u,float v,float uw,float vh,float w,float h,float[] border,float ppu) {}
    public static final class Node {
        public final String name;
        public final List<Node> children=new ArrayList<>();
        private final float[] rect=new float[10],rot;
        private final float z;
        public boolean visible;
        /** Factors on top of the scale of the prefab, and a shift in units of the parent. */
        public float scaleX=1,scaleY=1,shiftX,shiftY;
        /** r g b a of the image or of the text; copy of the prefab. */
        public float[] color={1,1,1,1};
        /** Name of the picture in the atlas; null is plain colour. */
        public String sprite;
        /** Part that a filled image shows. */
        public float fill=1;
        /** May hold &lt;color=...&gt; tags and line breaks. */
        public String text;
        private final float[] scale;
        private boolean image;
        private int type,method,origin,h,v;
        private boolean clockwise,aspect;
        private float density,size,spacing,line,largest;
        private float[] margin;
        private Node slider;private int direction;
        private Node(JsonObject o) {
            name=o.get("name").getAsString();visible=!o.has("off");
            read(o,"rect",rect);z=o.get("z").getAsFloat();
            scale=read(o,"scale",new float[3]);rot=read(o,"rot",new float[4]);
            if(o.has("image")) {
                JsonObject i=o.getAsJsonObject("image");image=true;
                sprite=i.get("sprite").isJsonNull()?null:i.get("sprite").getAsString();read(i,"color",color);
                type=i.get("type").getAsInt();method=i.get("method").getAsInt();origin=i.get("origin").getAsInt();
                clockwise=i.get("clockwise").getAsInt()!=0;aspect=i.get("aspect").getAsInt()!=0;fill=i.get("fill").getAsFloat();density=i.get("density").getAsFloat();
            }
            if(o.has("text")) {
                JsonObject t=o.getAsJsonObject("text");
                text=t.get("text").getAsString();read(t,"color",color);size=t.get("size").getAsFloat();largest=t.get("auto").getAsInt()!=0?t.get("max").getAsFloat():0;
                h=t.get("h").getAsInt();v=t.get("v").getAsInt();spacing=t.get("spacing").getAsFloat()/100;line=t.get("line").getAsFloat()/100;margin=read(t,"margin",new float[4]);
            }
        }
        private static float[] read(JsonObject o,String key,float[] out) {
            JsonArray a=o.getAsJsonArray(key);
            for(int i=0;i<out.length && i<a.size();i++)out[i]=a.get(i).getAsFloat();
            return out;
        }
        /** Child by names separated with '/'; the first name may be at any depth. */
        public Node find(String path) {
            Node n=search(path);
            if(n==null)throw new IllegalArgumentException("No node "+path+" in "+name);
            return n;
        }
        private Node search(String path) {
            int i=path.indexOf('/');String head=i<0?path:path.substring(0,i);
            Deque<Node> open=new ArrayDeque<>(children);
            while(!open.isEmpty()) {
                Node n=open.poll();
                if(n.name.equals(head)) {
                    Node r=i<0?n:n.child(path.substring(i+1));
                    if(r!=null)return r;
                }
                open.addAll(n.children);
            }
            return null;
        }
        private Node child(String path) {
            int i=path.indexOf('/');String head=i<0?path:path.substring(0,i);
            for(Node n:children)if(n.name.equals(head)) {
                Node r=i<0?n:n.child(path.substring(i+1));
                if(r!=null)return r;
            }
            return null;
        }
        /** Moves the fill of a Slider, 0..1. */
        public Node value(double value) {
            float f=(float)Math.max(0,Math.min(1,value));
            if(slider==null)throw new IllegalStateException(name+" is not a slider");
            if(slider.image && slider.type==3) {slider.fill=f;return this;}
            slider.rect[0]=slider.rect[1]=0;slider.rect[2]=slider.rect[3]=1;
            switch(direction) {case 0->slider.rect[2]=f;case 1->slider.rect[0]=1-f;case 2->slider.rect[3]=f;default->slider.rect[1]=1-f;}
            return this;
        }
        /** The node that a Slider stretches. */
        public Node fillNode() {return slider;}
        public Node color(double r,double g,double b,double a) {color[0]=(float)r;color[1]=(float)g;color[2]=(float)b;color[3]=(float)a;return this;}
        public Node rgb(int rgb) {color[0]=(rgb>>16&255)/255f;color[1]=(rgb>>8&255)/255f;color[2]=(rgb&255)/255f;return this;}
        public Node show(boolean on) {visible=on;return this;}
        /** Size of a RectTransform whose anchors are one point. */
        public Node size(double w,double h) {rect[6]=(float)w;rect[7]=(float)h;return this;}
        /** Anchored position of the RectTransform. */
        public Node place(double x,double y) {rect[4]=(float)x;rect[5]=(float)y;return this;}
    }
    private final Map<String,Sprite> sprites=new HashMap<>();
    private final Map<String,Node> roots=new HashMap<>();
    private final ResourceLocation texture;
    private final float px,padX,padY,ascent,advance,lineHeight,top,cap;
    private BufferBuilder buffer;

    /** @param path assets path without extension, as "mod:ui/hud" */
    public UnityCanvas(String path) {
        texture=new ResourceLocation(path+".png");
        try(Reader in=new InputStreamReader(Minecraft.getMinecraft().getResourceManager().getResource(new ResourceLocation(path+".json")).getInputStream(),StandardCharsets.UTF_8)) {
            JsonObject o=new JsonParser().parse(in).getAsJsonObject(),f=o.getAsJsonObject("font");
            float w=o.getAsJsonArray("atlas").get(0).getAsFloat(),h=o.getAsJsonArray("atlas").get(1).getAsFloat();
            px=f.get("px").getAsFloat();padX=f.getAsJsonArray("pad").get(0).getAsFloat()/px;padY=f.getAsJsonArray("pad").get(1).getAsFloat()/px;
            ascent=f.get("ascent").getAsFloat();advance=f.get("advance").getAsFloat();lineHeight=f.get("line").getAsFloat();top=f.get("top").getAsFloat();cap=f.get("cap").getAsFloat();
            for(var e:o.getAsJsonObject("sprites").entrySet()) {
                JsonObject s=e.getValue().getAsJsonObject();float[] at=Node.read(s,"at",new float[4]);
                float[] size=s.has("size")?Node.read(s,"size",new float[2]):new float[]{at[2],at[3]},border=s.has("border")?Node.read(s,"border",new float[4]):new float[4];
                sprites.put(e.getKey(),new Sprite(at[0]/w,at[1]/h,at[2]/w,at[3]/h,size[0],size[1],border,s.has("ppu")?s.get("ppu").getAsFloat():100));
            }
            JsonArray list=o.getAsJsonArray("nodes");List<Node> nodes=new ArrayList<>();
            for(JsonElement e:list)nodes.add(new Node(e.getAsJsonObject()));
            for(int i=0;i<nodes.size();i++) {
                JsonObject n=list.get(i).getAsJsonObject();Node node=nodes.get(i);
                for(JsonElement c:n.getAsJsonArray("children"))node.children.add(nodes.get(c.getAsInt()));
                if(n.has("slider")) {
                    JsonObject s=n.getAsJsonObject("slider");node.direction=s.get("dir").getAsInt();
                    if(s.get("fill").getAsInt()>=0) {node.slider=nodes.get(s.get("fill").getAsInt());node.value(s.get("value").getAsFloat());}
                }
            }
            for(var e:o.getAsJsonObject("roots").entrySet())roots.put(e.getKey(),nodes.get(e.getValue().getAsInt()));
        } catch(IOException e) {throw new UncheckedIOException(e);}
    }
    public Node root(String key) {
        Node n=roots.get(key);
        if(n==null)throw new IllegalArgumentException("No canvas "+key);
        return n;
    }

    /** Draws a tree inside a parent of the given size; x right, y up, the parent's middle at the origin of the matrix. */
    public void draw(Node root,double width,double height) {
        try(RenderScope state=new RenderScope(true)) {
            disableCull();disableDepth();depthMask(false);enableBlend();enableAlpha();alphaFunc(GL11.GL_GREATER,.004f);
            tryBlendFuncSeparate(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ZERO);
            Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
            buffer=Tessellator.getInstance().getBuffer();
            buffer.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_COLOR);
            node(root,new float[]{1,0,0,0, 0,1,0,0, 0,0,1,0},(float)-width/2,(float)-height/2,(float)width,(float)height);
            Tessellator.getInstance().draw();
        }
    }
    /** Draws a tree of a screen space canvas in the matrix of the GUI. @param width height size of the GUI in its units */
    public void screen(Node root,double width,double height,double scale) {
        pushMatrix();translate(width/2,height/2,0);scale(scale,-scale,1);
        try {draw(root,width/scale,height/scale);} finally {popMatrix();}
    }
    private float[] m;
    private void node(Node n,float[] parent,float px0,float py0,float pw,float ph) {
        if(!n.visible)return;
        float[] r=n.rect;
        float w=(r[2]-r[0])*pw+r[6],h=(r[3]-r[1])*ph+r[7];
        float x=px0+(r[0]+(r[2]-r[0])*r[8])*pw+r[4]+n.shiftX,y=py0+(r[1]+(r[3]-r[1])*r[9])*ph+r[5]+n.shiftY;
        float a=n.rot[0],b=n.rot[1],c=n.rot[2],d=n.rot[3],sx=n.scale[0]*n.scaleX,sy=n.scale[1]*n.scaleY,sz=n.scale[2];
        float[] l={(1-2*(b*b+c*c))*sx,2*(a*b-c*d)*sy,2*(a*c+b*d)*sz,x, 2*(a*b+c*d)*sx,(1-2*(a*a+c*c))*sy,2*(b*c-a*d)*sz,y, 2*(a*c-b*d)*sx,2*(b*c+a*d)*sy,(1-2*(a*a+b*b))*sz,n.z};
        float[] own=new float[12];
        for(int i=0;i<3;i++)for(int j=0;j<4;j++)own[i*4+j]=parent[i*4]*l[j]+parent[i*4+1]*l[4+j]+parent[i*4+2]*l[8+j]+(j==3?parent[i*4+3]:0);
        float x0=-w*r[8],y0=-h*r[9];
        m=own;
        if(n.color[3]>.003f) {
            if(n.image)image(n,x0,y0,w,h);
            if(n.text!=null && !n.text.isEmpty())text(n,x0,y0,w,h);
        }
        for(Node k:n.children)node(k,own,x0,y0,w,h);
    }
    private void vertex(float x,float y,float u,float v,float[] c) {
        buffer.pos(m[0]*x+m[1]*y+m[3],m[4]*x+m[5]*y+m[7],m[8]*x+m[9]*y+m[11]).tex(u,v).color(c[0],c[1],c[2],Math.min(1,c[3])).endVertex();
    }
    /** u v from 0,0 at the lower left of the sprite. */
    private void quad(Sprite s,float x0,float y0,float x1,float y1,float u0,float v0,float u1,float v1,float[] c) {
        if(x1<=x0 || y1<=y0)return;
        float a=s.u+u0*s.uw,b=s.u+u1*s.uw,t=s.v+(1-v1)*s.vh,o=s.v+(1-v0)*s.vh;
        vertex(x0,y0,a,o,c);vertex(x1,y0,b,o,c);vertex(x1,y1,b,t,c);vertex(x0,y1,a,t,c);
    }
    private void image(Node n,float x,float y,float w,float h) {
        if(w<=0 || h<=0)return;
        Sprite s=n.sprite==null?null:sprites.get(n.sprite);
        if(s==null) {
            s=sprites.get("white");
            float f=n.type==3?n.fill:1;
            quad(s,x,y,n.type==3 && n.method==1?x+w:x+w*f,n.type==3 && n.method==1?y+h*f:y+h,.4f,.4f,.6f,.6f,n.color);return;
        }
        if(n.type==1 && s.border[0]+s.border[1]+s.border[2]+s.border[3]>0) {
            float k=100/s.ppu/n.density,l=s.border[0]*k,b=s.border[1]*k,r=s.border[2]*k,t=s.border[3]*k;
            if(l+r>w) {float q=w/(l+r);l*=q;r*=q;}
            if(b+t>h) {float q=h/(b+t);b*=q;t*=q;}
            float[] xs={x,x+l,x+w-r,x+w},ys={y,y+b,y+h-t,y+h},us={0,s.border[0]/s.w,1-s.border[2]/s.w,1},vs={0,s.border[1]/s.h,1-s.border[3]/s.h,1};
            for(int i=0;i<3;i++)for(int j=0;j<3;j++)quad(s,xs[i],ys[j],xs[i+1],ys[j+1],us[i],vs[j],us[i+1],vs[j+1],n.color);
            return;
        }
        if(n.aspect) {
            float q=s.w/s.h;
            if(w/h>q) {float nw=h*q;x+=(w-nw)*n.rect[8];w=nw;} else {float nh=w/q;y+=(h-nh)*n.rect[9];h=nh;}
        }
        if(n.type!=3 || n.fill>=1) {quad(s,x,y,x+w,y+h,0,0,1,1,n.color);return;}
        float f=n.fill;
        if(f<=.001f)return;
        if(n.method==0) {
            if(n.origin==0)quad(s,x,y,x+w*f,y+h,0,0,f,1,n.color);else quad(s,x+w*(1-f),y,x+w,y+h,1-f,0,1,1,n.color);
        } else if(n.method==1) {
            if(n.origin==0)quad(s,x,y,x+w,y+h*f,0,0,1,f,n.color);else quad(s,x,y+h*(1-f),x+w,y+h,0,1-f,1,1,n.color);
        } else {
            double start=Math.toRadians(new int[]{-90,0,90,180}[n.origin&3]),sweep=Math.PI*2*f*(n.clockwise?-1:1);
            int steps=Math.max(2,(int)(f*72));
            for(int i=0;i<steps;i++) {
                edge(s,n,x,y,w,h,start+sweep*i/steps,true);edge(s,n,x,y,w,h,start+sweep*(i+1)/steps,false);
            }
        }
    }
    private void edge(Sprite s,Node n,float x,float y,float w,float h,double angle,boolean first) {
        double c=Math.cos(angle),q=Math.sin(angle),t=.5/Math.max(Math.abs(c),Math.abs(q));
        float a=(float)(.5+c*t),b=(float)(.5+q*t);
        if(first)point(s,n,x,y,w,h,.5f,.5f);
        point(s,n,x,y,w,h,a,b);
        if(!first)point(s,n,x,y,w,h,.5f,.5f);
    }
    private void point(Sprite s,Node n,float x,float y,float w,float h,float a,float b) {vertex(x+w*a,y+h*b,s.u+a*s.uw,s.v+(1-b)*s.vh,n.color);}

    private static final Map<String,Integer> COLORS=Map.of("orange",0xff8000,"green",0x00ff00,"red",0xff0000,"grey",0x808080,"yellow",0xffeb04,"blue",0x0000ff,"white",0xffffff);
    private void text(Node n,float x,float y,float w,float h) {
        x+=n.margin[0];w-=n.margin[0]+n.margin[2];y+=n.margin[3];h-=n.margin[1]+n.margin[3];
        String[] rows=n.text.split("\n",-1);
        int count=rows.length;
        while(count>1 && rows[count-1].isEmpty())count--;
        float size=n.size,baseline;
        if(n.largest>0) {
            int longest=1;
            for(String s:rows)longest=Math.max(longest,s.replaceAll("<[^>]*>","").length());
            size=Math.min(n.largest,Math.min(h/(top+(count-1)*(lineHeight+n.line)),w/(longest*(advance+n.spacing))));
        }
        float step=size*(lineHeight+n.line),wide=size*(advance+n.spacing);
        baseline=switch(n.v) {
            case 512->y+h/2+((count-1)*step-size*top)/2;
            case 1024->y+(count-1)*step;
            case 2048->y+h/2;
            case 4096,8192->y+h/2+((count-1)*step-size*cap)/2;
            default->y+h-size*top;
        };
        float[] color=n.color.clone();
        for(int i=0;i<count;i++,baseline-=step) {
            String row=rows[i];int visible=row.replaceAll("<[^>]*>","").length();
            float length=visible*wide-size*n.spacing,cx=n.h==2 || n.h==32?x+(w-length)/2:n.h==4?x+w-length:x;
            for(int k=0;k<row.length();k++) {
                char ch=row.charAt(k);
                if(ch=='<') {
                    int end=row.indexOf('>',k);
                    if(end>0) {
                        String tag=row.substring(k+1,end);
                        if(tag.startsWith("color=")) {
                            String value=tag.substring(6);
                            int rgb=value.startsWith("#")?(int)Long.parseLong(value.substring(1,7),16):COLORS.getOrDefault(value,0xffffff);
                            color[0]=(rgb>>16)/255f;color[1]=(rgb>>8&255)/255f;color[2]=(rgb&255)/255f;
                        } else if(tag.equals("/color"))System.arraycopy(n.color,0,color,0,3);
                        k=end;continue;
                    }
                }
                Sprite s=sprites.get("#"+(int)ch);
                if(s!=null) {
                    float gx=cx-padX*size,gy=baseline+(ascent+padY)*size;
                    quad(s,gx,gy-s.h/px*size,gx+s.w/px*size,gy,0,0,1,1,color);
                }
                cx+=wide;
            }
        }
    }
}

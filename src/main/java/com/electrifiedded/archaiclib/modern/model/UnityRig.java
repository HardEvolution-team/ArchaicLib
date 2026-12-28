package com.electrifiedded.archaiclib.modern.model;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/**
 * Model hierarchy of a Unity prefab or scene from tools/unity_rig.py: materials, one mesh skinned to bones
 * (a rigid part has one bone) and the original clips as bone matrices. Left-handed as in Unity: x right, y up,
 * z forward; mirror one axis when drawing. No GL here, see modern.client.RigRenderer.
 */
public final class UnityRig {
    public static final int OPAQUE=0, CUTOUT=1, BLEND=2, ADD=3;

    public static final class Material {
        public final String texture;
        /** r g b a */
        public final float[] color;
        /** r g b */
        public final float[] emission;
        public final int mode;
        Material(String t,float[] c,float[] e,int m) {texture=t;color=c;emission=e;mode=m;}
    }
    public static final class Part {
        public final Material material;
        public final int[] indices;
        Part(Material m,int[] i) {material=m;indices=i;}
    }
    public final class Clip {
        public final String name;
        /** Seconds, the speed of the animator state included. */
        public final float duration;
        public final boolean loop;
        private final float[][] frames;
        Clip(String n,float d,boolean l,float[][] f) {name=n;duration=d;loop=l;frames=f;}
        /** Bone matrices (3x4, row by row) at a time; a clip without loop stays on its last frame. */
        public float[] sample(float seconds,float[] out) {
            if(out==null)out=new float[bones*12];
            float t=Math.max(0,seconds);
            if(duration>0)t=loop?t%duration/duration:Math.min(1,t/duration);
            t=duration>0?t*(frames.length-1):0;
            int i=Math.min((int)t,frames.length-1);
            float[] a=frames[i],b=frames[Math.min(i+1,frames.length-1)];
            float f=t-i;
            for(int k=0;k<out.length;k++)out[k]=a[k]+(b[k]-a[k])*f;
            return out;
        }
    }

    public final Material[] materials;
    public final Part[] parts;
    public final int bones,vertices;
    private final String[] names;
    private final Map<String,Clip> clips=new LinkedHashMap<>();
    /** x y z, normal, u v, four weights */
    private final float[] mesh;
    private final short[] ids;

    public static UnityRig read(InputStream input) throws IOException {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(input)))) {return new UnityRig(in);}
        catch(RuntimeException e) {throw new IOException("Invalid rig",e);}
    }
    private static String text(DataInputStream in) throws IOException {
        byte[] b=new byte[in.readUnsignedShort()];in.readFully(b);
        return new String(b,StandardCharsets.UTF_8);
    }
    private static float[] floats(DataInputStream in,int n) throws IOException {
        byte[] b=new byte[Math.multiplyExact(n,4)];in.readFully(b);
        float[] f=new float[n];ByteBuffer.wrap(b).asFloatBuffer().get(f);
        return f;
    }
    private static int count(DataInputStream in,int max) throws IOException {
        int n=in.readInt();
        if(n<0 || n>max)throw new IOException("Invalid rig");
        return n;
    }
    private UnityRig(DataInputStream in) throws IOException {
        if(in.readInt()!=0x55524947)throw new IOException("Not a rig");
        materials=new Material[count(in,4096)];
        for(int i=0;i<materials.length;i++)materials[i]=new Material(text(in),floats(in,4),floats(in,3),in.readInt());
        bones=count(in,4096);
        names=new String[bones];
        for(int i=0;i<bones;i++)names[i]=text(in);
        vertices=count(in,1<<20);
        mesh=floats(in,vertices*12);
        ids=new short[vertices*4];
        for(int i=0;i<ids.length;i++)if((ids[i]=in.readShort())<0 || ids[i]>=bones)throw new IOException("Invalid bone");
        parts=new Part[count(in,65536)];
        for(int i=0;i<parts.length;i++) {
            Material m=materials[in.readInt()];
            int[] index=new int[count(in,1<<22)];
            for(int j=0;j<index.length;j++)if((index[j]=in.readInt())<0 || index[j]>=vertices)throw new IOException("Invalid index");
            parts[i]=new Part(m,index);
        }
        for(int n=count(in,4096);n>0;n--) {
            String name=text(in);
            float duration=in.readFloat();
            boolean loop=in.readInt()!=0;
            float[][] frames=new float[Math.max(1,count(in,65536))][];
            for(int i=0;i<frames.length;i++)frames[i]=floats(in,bones*12);
            clips.put(name,new Clip(name,duration,loop,frames));
        }
    }

    public Clip clip(String name) {return clips.get(name);}
    public boolean has(String name) {return clips.containsKey(name);}
    /** Bone of an anchor (a muzzle, a hand) or -1. */
    public int bone(String name) {return Arrays.asList(names).indexOf(name);}
    public float u(int vertex) {return mesh[vertex*12+6];}
    public float v(int vertex) {return mesh[vertex*12+7];}

    /** Skins the mesh: x y z and normal of every vertex. */
    public float[] skin(float[] pose,float[] out) {
        if(out==null || out.length<vertices*6)out=new float[vertices*6];
        for(int i=0;i<vertices;i++) {
            int s=i*12,o=i*6;
            float x=mesh[s],y=mesh[s+1],z=mesh[s+2],nx=mesh[s+3],ny=mesh[s+4],nz=mesh[s+5];
            for(int r=0;r<3;r++) {
                float p=0,n=0;
                for(int k=0;k<4;k++) {
                    float w=mesh[s+8+k];
                    if(w==0)continue;
                    int m=ids[i*4+k]*12+r*4;
                    p+=w*(pose[m]*x+pose[m+1]*y+pose[m+2]*z+pose[m+3]);
                    n+=w*(pose[m]*nx+pose[m+1]*ny+pose[m+2]*nz);
                }
                out[o+r]=p;out[o+3+r]=n;
            }
        }
        return out;
    }
    /** min x y z, max x y z of a pose. */
    public float[] bounds(float[] pose) {
        float[] v=skin(pose,null),b={1e9f,1e9f,1e9f,-1e9f,-1e9f,-1e9f};
        for(Part p:parts)for(int i:p.indices)for(int k=0;k<3;k++) {
            b[k]=Math.min(b[k],v[i*6+k]);b[k+3]=Math.max(b[k+3],v[i*6+k]);
        }
        return b;
    }
}

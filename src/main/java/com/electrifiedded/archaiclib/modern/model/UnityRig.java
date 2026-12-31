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
            return mix(a,b,f,out);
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

    /**
     * Goes from one pose to another without squeezing the model: each bone turns the short way round instead of being
     * averaged number by number, which flattens it at large angles. out may be a or b.
     */
    public static float[] mix(float[] a,float[] b,float f,float[] out) {
        if(out==null)out=new float[a.length];
        if(f<=0 || f>=1) {float[] s=f<=0?a:b;if(s!=out)System.arraycopy(s,0,out,0,out.length);return out;}
        double[] p=new double[4],q=new double[4];
        for(int o=0;o+11<out.length;o+=12) {
            double same=0,la=0,lb=0;
            for(int r=0;r<3;r++)for(int c=0;c<3;c++) {double x=a[o+r*4+c],y=b[o+r*4+c];same+=x*y;la+=x*x;lb+=y*y;}
            // less than about 6 degrees apart: the plain average is as good
            boolean turn=la>1e-9 && lb>1e-9 && same<.9945*Math.sqrt(la*lb);
            if(!turn || !quaternion(a,o,p) || !quaternion(b,o,q)) {
                for(int k=o;k<o+12;k++)out[k]=a[k]+(b[k]-a[k])*f;
                continue;
            }
            double sx=length(a,o,0)*(1-f)+length(b,o,0)*f,sy=length(a,o,1)*(1-f)+length(b,o,1)*f,sz=length(a,o,2)*(1-f)+length(b,o,2)*f;
            if(determinant(a,o)<0)sx=-sx;
            double dot=p[0]*q[0]+p[1]*q[1]+p[2]*q[2]+p[3]*q[3],sign=dot<0?-1:1;
            dot=Math.min(1,Math.abs(dot));
            double angle=Math.acos(dot),s=Math.sin(angle),wa=s<1e-4?1-f:Math.sin((1-f)*angle)/s,wb=(s<1e-4?f:Math.sin(f*angle)/s)*sign;
            double x=p[0]*wa+q[0]*wb,y=p[1]*wa+q[1]*wb,z=p[2]*wa+q[2]*wb,w=p[3]*wa+q[3]*wb;
            for(int r=0;r<3;r++)out[o+r*4+3]=a[o+r*4+3]+(b[o+r*4+3]-a[o+r*4+3])*f;
            out[o]=(float)((1-2*(y*y+z*z))*sx);out[o+1]=(float)(2*(x*y-z*w)*sy);out[o+2]=(float)(2*(x*z+y*w)*sz);
            out[o+4]=(float)(2*(x*y+z*w)*sx);out[o+5]=(float)((1-2*(x*x+z*z))*sy);out[o+6]=(float)(2*(y*z-x*w)*sz);
            out[o+8]=(float)(2*(x*z-y*w)*sx);out[o+9]=(float)(2*(y*z+x*w)*sy);out[o+10]=(float)((1-2*(x*x+y*y))*sz);
        }
        return out;
    }
    private static double length(float[] m,int o,int c) {return Math.sqrt(m[o+c]*m[o+c]+m[o+4+c]*m[o+4+c]+m[o+8+c]*m[o+8+c]);}
    private static double determinant(float[] m,int o) {
        return m[o]*(m[o+5]*m[o+10]-m[o+6]*m[o+9])-m[o+1]*(m[o+4]*m[o+10]-m[o+6]*m[o+8])+m[o+2]*(m[o+4]*m[o+9]-m[o+5]*m[o+8]);
    }
    private static boolean quaternion(float[] m,int o,double[] q) {
        double a=length(m,o,0),b=length(m,o,1),c=length(m,o,2);
        if(a<1e-6 || b<1e-6 || c<1e-6)return false;
        if(determinant(m,o)<0)a=-a;
        double r00=m[o]/a,r01=m[o+1]/b,r02=m[o+2]/c,r10=m[o+4]/a,r11=m[o+5]/b,r12=m[o+6]/c,r20=m[o+8]/a,r21=m[o+9]/b,r22=m[o+10]/c,t=r00+r11+r22;
        if(t>0) {double s=Math.sqrt(t+1)*2;q[3]=s/4;q[0]=(r21-r12)/s;q[1]=(r02-r20)/s;q[2]=(r10-r01)/s;}
        else if(r00>r11 && r00>r22) {double s=Math.sqrt(1+r00-r11-r22)*2;q[3]=(r21-r12)/s;q[0]=s/4;q[1]=(r01+r10)/s;q[2]=(r02+r20)/s;}
        else if(r11>r22) {double s=Math.sqrt(1+r11-r00-r22)*2;q[3]=(r02-r20)/s;q[0]=(r01+r10)/s;q[1]=s/4;q[2]=(r12+r21)/s;}
        else {double s=Math.sqrt(1+r22-r00-r11)*2;q[3]=(r10-r01)/s;q[0]=(r02+r20)/s;q[1]=(r12+r21)/s;q[2]=s/4;}
        double l=Math.sqrt(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]+q[3]*q[3]);
        for(int i=0;i<4;i++)q[i]/=l;
        return l>1e-6;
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

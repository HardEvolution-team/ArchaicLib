package com.electrifiedded.archaiclib.modern.model;

import java.io.*;
import java.util.*;
import net.minecraft.util.ResourceLocation;

/**
 * A skinned mesh whose pose is computed while the game runs (".rsk"): XNA "SkinnedModel" characters that blend clips
 * and turn single bones. A pose holds one 3x4 matrix per bone, relative to its parent. "Before" in the turn methods is
 * meant as in XNA: CreateRotationX(a) * bone turns the bone's content first, then applies the bone.
 */
public final class SkinRig {
    public final int vertices,bones;
    /** Indices of the triangles. */
    public final int[] triangles;
    /** Per vertex: position 3, normal 3, uv 2, weights 4. */
    public final float[] data;
    private final int[] joints,parents;
    private final float[] inverse;
    private final Map<String,float[]> clips=new HashMap<>();
    private static final Map<ResourceLocation,SkinRig> CACHE=new HashMap<>();

    public static synchronized SkinRig get(ResourceLocation id) {
        return CACHE.computeIfAbsent(id,k->{
            String path="/assets/"+k.getNamespace()+"/"+k.getPath();
            try(InputStream in=SkinRig.class.getResourceAsStream(path)) {
                if(in==null)throw new FileNotFoundException(path);
                return new SkinRig(new DataInputStream(new BufferedInputStream(in)));
            } catch(IOException e) {throw new UncheckedIOException(e);}
        });
    }

    private SkinRig(DataInputStream in) throws IOException {
        if(in.readInt()!=0x52534B31)throw new IOException("Not a RSK1 file");
        vertices=in.readInt();int indices=in.readInt();bones=in.readInt();int count=in.readInt();
        parents=new int[bones];
        for(int i=0;i<bones;i++)parents[i]=in.readInt();
        inverse=floats(in,bones*12);
        data=floats(in,vertices*12);
        joints=new int[vertices*4];
        for(int i=0;i<joints.length;i++)joints[i]=in.readUnsignedByte();
        triangles=new int[indices];
        for(int i=0;i<indices;i++)triangles[i]=in.readInt();
        for(int c=0;c<count;c++) {
            String name=in.readUTF();
            clips.put(name,floats(in,in.readInt()*bones*12));
        }
    }
    private static float[] floats(DataInputStream in,int n) throws IOException {
        byte[] raw=new byte[n*4];in.readFully(raw);
        float[] out=new float[n];
        java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(out);
        return out;
    }

    /** Length in seconds. Clips are kept at 60 frames a second. */
    public float length(String clip) {return (clips.get(clip).length/(bones*12)-1)/60f;}

    /** Local matrices of a clip at this time; the clip repeats. */
    public void sample(String clip,float seconds,float[] pose) {
        float[] c=clips.get(clip);
        int stride=bones*12,frames=c.length/stride;
        int frame=frames>1?(int)Math.floorMod((long)(seconds*60),(long)(frames-1)):0;
        System.arraycopy(c,frame*stride,pose,0,stride);
    }

    /** Moves one bone of a pose towards another pose, element by element (Matrix.Lerp). */
    public static void lerp(float[] pose,float[] target,int bone,float amount) {
        for(int i=bone*12;i<bone*12+12;i++)pose[i]+=(target[i]-pose[i])*amount;
    }
    public void lerp(float[] pose,float[] target,float amount) {
        for(int b=0;b<bones;b++)lerp(pose,target,b,amount);
    }

    /** CreateRotation(axis, angle) * bone; axis 0 = x, 1 = y, 2 = z, angle in radians. */
    public static void turn(float[] pose,int bone,int axis,float angle) {
        float c=(float)Math.cos(angle),s=(float)Math.sin(angle);
        int a=(axis+1)%3,b=(axis+2)%3;
        for(int row=bone*12;row<bone*12+12;row+=4) {
            float x=pose[row+a],y=pose[row+b];
            pose[row+a]=x*c+y*s;
            pose[row+b]=y*c-x*s;
        }
    }

    /** Skin matrices (bone in the model times its inverse bind pose) of a pose. Parents come before their children. */
    public void skin(float[] pose,float[] out) {
        float[] world=new float[bones*12];
        for(int b=0;b<bones;b++) {
            if(parents[b]<0)System.arraycopy(pose,b*12,world,b*12,12);
            else mul(world,parents[b]*12,pose,b*12,world,b*12);
        }
        for(int b=0;b<bones;b++)mul(world,b*12,inverse,b*12,out,b*12);
    }
    private static void mul(float[] a,int ai,float[] b,int bi,float[] out,int oi) {
        for(int r=0;r<3;r++) {
            float x=a[ai+r*4],y=a[ai+r*4+1],z=a[ai+r*4+2],w=a[ai+r*4+3];
            for(int c=0;c<4;c++)out[oi+r*4+c]=x*b[bi+c]+y*b[bi+4+c]+z*b[bi+8+c]+(c==3?w:0);
        }
    }

    /** Position (3) and normal (3) of every vertex under these skin matrices. */
    public void vertices(float[] skin,float[] out) {
        for(int v=0;v<vertices;v++) {
            int d=v*12;
            float x=data[d],y=data[d+1],z=data[d+2],nx=data[d+3],ny=data[d+4],nz=data[d+5];
            for(int i=v*6;i<v*6+6;i++)out[i]=0;
            for(int k=0;k<4;k++) {
                float w=data[d+8+k];
                if(w==0)continue;
                int m=joints[v*4+k]*12;
                for(int r=0;r<3;r++,m+=4) {
                    out[v*6+r]+=w*(skin[m]*x+skin[m+1]*y+skin[m+2]*z+skin[m+3]);
                    out[v*6+3+r]+=w*(skin[m]*nx+skin[m+1]*ny+skin[m+2]*nz);
                }
            }
        }
    }
}

package com.electrifiedded.archaiclib.modern.model;

import java.io.*;
import java.util.*;
import net.minecraft.util.ResourceLocation;

/**
 * A mesh with its bone matrices baked for every frame (".bsk"), as XNA games keep crowds (SkinningDataX).
 * Also holds static meshes (no bones). A file with
 * -1 frames names another one whose animation it shares (a crowd of different bodies on one skeleton). Read from the class path, so both sides can ask for clip lengths.
 */
public final class BakedSkin {
    public final int vertices,bones,frames;
    /** End of each clip (exclusive), in frames. */
    public final int[] clips;
    /** Indices of the triangles. */
    public final int[] triangles;
    /** Per vertex: position 3, normal 3, uv 2, weights 4. */
    public final float[] data;
    private final int[] joints;
    private final int stride;
    /** frames * bones * 3 rows of 4. */
    private final float[] matrices;
    private static final Map<ResourceLocation,BakedSkin> CACHE=new HashMap<>();

    public static synchronized BakedSkin get(ResourceLocation id) {
        BakedSkin skin=CACHE.get(id);
        if(skin!=null)return skin;
        String path="/assets/"+id.getNamespace()+"/"+id.getPath();
        try(InputStream in=BakedSkin.class.getResourceAsStream(path)) {
            if(in==null)throw new FileNotFoundException(path);
            CACHE.put(id,skin=new BakedSkin(new DataInputStream(new BufferedInputStream(in))));
        } catch(IOException e) {throw new UncheckedIOException(e);}
        return skin;
    }

    private BakedSkin(DataInputStream in) throws IOException {
        if(in.readInt()!=0x42534B31)throw new IOException("Not a BSK1 file");
        vertices=in.readInt();int indices=in.readInt();bones=in.readInt();int count=in.readInt();
        int[] ends=new int[in.readInt()];
        for(int i=0;i<ends.length;i++)ends[i]=in.readInt();
        data=floats(in,vertices*12);
        joints=new int[vertices*4];
        for(int i=0;i<joints.length;i++)joints[i]=in.readUnsignedByte();
        triangles=new int[indices];
        for(int i=0;i<indices;i++)triangles[i]=in.readInt();
        if(count<0) {
            BakedSkin source=get(new ResourceLocation(in.readUTF()));
            if(source.bones<bones)throw new IOException("Shared animation has too few bones");
            // indexed by the bone count of the source
            stride=source.bones;frames=source.frames;clips=source.clips;matrices=source.matrices;
        } else {
            stride=bones;frames=count;clips=ends;matrices=floats(in,count*bones*12);
        }
    }
    private static float[] floats(DataInputStream in,int n) throws IOException {
        byte[] raw=new byte[n*4];in.readFully(raw);
        float[] out=new float[n];
        java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(out);
        return out;
    }

    public int start(int clip) {return clip==0?0:clips[clip-1];}
    public int length(int clip) {return clips[clip]-start(clip);}

    /** Where a point that hangs on a bone is in this frame; out gets x y z. */
    public void point(int frame,int bone,double x,double y,double z,double[] out) {
        int m=(Math.max(0,Math.min(frames-1,frame))*stride+bone)*12;
        for(int r=0;r<3;r++,m+=4)out[r]=matrices[m]*x+matrices[m+1]*y+matrices[m+2]*z+matrices[m+3];
    }
    /** The rotation (rows of three, without scale) and place of a bone in this frame. */
    public float[] turn(int frame,int bone) {
        int m=(Math.max(0,Math.min(frames-1,frame))*stride+bone)*12;
        float[] t=new float[9];
        for(int c=0;c<3;c++) {
            float x=matrices[m+c],y=matrices[m+4+c],z=matrices[m+8+c],l=Math.max(1e-6f,(float)Math.sqrt(x*x+y*y+z*z));
            t[c]=x/l;t[3+c]=y/l;t[6+c]=z/l;
        }
        return t;
    }

    /** Position (3) and normal (3) of every vertex in this frame. */
    public void pose(int frame,float[] out) {
        for(int v=0;v<vertices;v++) {
            int d=v*12;
            float x=data[d],y=data[d+1],z=data[d+2],nx=data[d+3],ny=data[d+4],nz=data[d+5];
            if(bones==0) {System.arraycopy(data,d,out,v*6,6);continue;}
            for(int i=v*6;i<v*6+6;i++)out[i]=0;
            for(int k=0;k<4;k++) {
                float w=data[d+8+k];
                if(w==0)continue;
                int m=(frame*stride+joints[v*4+k])*12;
                for(int r=0;r<3;r++,m+=4) {
                    out[v*6+r]+=w*(matrices[m]*x+matrices[m+1]*y+matrices[m+2]*z+matrices[m+3]);
                    out[v*6+3+r]+=w*(matrices[m]*nx+matrices[m+1]*ny+matrices[m+2]*nz);
                }
            }
        }
    }
}

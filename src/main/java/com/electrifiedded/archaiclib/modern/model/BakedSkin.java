package com.electrifiedded.archaiclib.modern.model;

import java.io.*;
import java.util.*;
import net.minecraft.util.ResourceLocation;

/**
 * A mesh with its bone matrices baked for every frame (".bsk"), as XNA games keep crowds (SkinningDataX).
 * Also holds static meshes (no bones). Read from the class path, so both sides can ask for clip lengths.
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
    /** frames * bones * 3 rows of 4. */
    private final float[] matrices;
    private static final Map<ResourceLocation,BakedSkin> CACHE=new HashMap<>();

    public static synchronized BakedSkin get(ResourceLocation id) {
        return CACHE.computeIfAbsent(id,k->{
            String path="/assets/"+k.getNamespace()+"/"+k.getPath();
            try(InputStream in=BakedSkin.class.getResourceAsStream(path)) {
                if(in==null)throw new FileNotFoundException(path);
                return new BakedSkin(new DataInputStream(new BufferedInputStream(in)));
            } catch(IOException e) {throw new UncheckedIOException(e);}
        });
    }

    private BakedSkin(DataInputStream in) throws IOException {
        if(in.readInt()!=0x42534B31)throw new IOException("Not a BSK1 file");
        vertices=in.readInt();int indices=in.readInt();bones=in.readInt();frames=in.readInt();
        clips=new int[in.readInt()];
        for(int i=0;i<clips.length;i++)clips[i]=in.readInt();
        data=floats(in,vertices*12);
        joints=new int[vertices*4];
        for(int i=0;i<joints.length;i++)joints[i]=in.readUnsignedByte();
        triangles=new int[indices];
        for(int i=0;i<indices;i++)triangles[i]=in.readInt();
        matrices=floats(in,frames*bones*12);
    }
    private static float[] floats(DataInputStream in,int n) throws IOException {
        byte[] raw=new byte[n*4];in.readFully(raw);
        float[] out=new float[n];
        java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(out);
        return out;
    }

    public int start(int clip) {return clip==0?0:clips[clip-1];}
    public int length(int clip) {return clips[clip]-start(clip);}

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
                int m=(frame*bones+joints[v*4+k])*12;
                for(int r=0;r<3;r++,m+=4) {
                    out[v*6+r]+=w*(matrices[m]*x+matrices[m+1]*y+matrices[m+2]*z+matrices[m+3]);
                    out[v*6+3+r]+=w*(matrices[m]*nx+matrices[m+1]*ny+matrices[m+2]*nz);
                }
            }
        }
    }
}

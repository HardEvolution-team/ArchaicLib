package com.electrifiedded.archaiclib.modern.model;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Uncompressed Unity 2018 Mesh YAML, static triangle submeshes in bind pose. */
public final class UnityMesh {
    private static final Pattern CHANNEL = Pattern.compile("- stream: (\\d+)\\s+offset: (\\d+)\\s+format: (\\d+)\\s+dimension: (\\d+)");
    private static final Pattern PART = Pattern.compile("firstByte: (\\d+)\\s+indexCount: (\\d+)\\s+topology: (\\d+)\\s+baseVertex: (\\d+)");
    private static final int[] SIZE = {4,2,1,1,2,2,1,1,2,2,4,4};
    private final float[] vertices;
    private final int[] indices;

    private static String field(String s, String key) throws IOException {
        int i=s.indexOf(" "+key+":");
        if(i<0) throw new IOException("Missing "+key);
        return s.substring(i+key.length()+2,s.indexOf('\n',i)).trim();
    }

    private static ByteBuffer bytes(String s,String key) throws IOException {
        return ByteBuffer.wrap(HexFormat.of().parseHex(field(s,key))).order(ByteOrder.LITTLE_ENDIAN);
    }

    public static UnityMesh read(InputStream input) throws IOException {
        try { return new UnityMesh(new String(input.readAllBytes(),StandardCharsets.UTF_8)); }
        catch(RuntimeException e) { throw new IOException("Invalid Unity mesh",e); }
    }

    private UnityMesh(String s) throws IOException {
        int n=Integer.parseInt(field(s,"m_VertexCount"));
        ByteBuffer data=bytes(s,"_typelessdata"), idx=bytes(s,"m_IndexBuffer");
        int width=field(s,"m_IndexFormat").equals("0") ? 2 : 4;
        int[] stride=new int[16], start=new int[16];
        List<int[]> channels=new ArrayList<>();
        Matcher m=CHANNEL.matcher(s);
        while(m.find()) {
            int stream=Integer.parseInt(m.group(1)), offset=Integer.parseInt(m.group(2));
            // Unity 2022 encodes channel flags above the dimension nibble (e.g. 0x34).
            int format=Integer.parseInt(m.group(3)), dim=Integer.parseInt(m.group(4)) & 15;
            channels.add(new int[]{stream,offset,format,dim});
            if(dim>0) stride[stream]=Math.max(stride[stream],offset+dim*SIZE[format]);
        }
        if(n<=0 || n>data.limit()/12 || channels.get(0)[3]<3 || !idx.hasRemaining())
            throw new IOException("No indexed positions");
        for(int i=1;i<start.length;i++) start[i]=start[i-1]+((stride[i-1]*n+15)&~15);
        vertices=new float[n*5];
        for(int channel : new int[]{0,4}) {
            int[] c=channels.get(channel);
            if(c[3]==0) continue;
            if(c[2]>1) throw new IOException("Unsupported channel format "+c[2]);
            for(int i=0;i<n;i++) {
                int base=start[c[0]]+i*stride[c[0]]+c[1];
                for(int j=0;j<(channel==0?3:2);j++) {
                    float v=c[2]==0?data.getFloat(base+4*j):Float.float16ToFloat(data.getShort(base+2*j));
                    if(!Float.isFinite(v)) {
                        if(channel==0) throw new IOException("Invalid position");
                        v=0; // Some exporters leave unused UVs undefined.
                    }
                    vertices[5*i+(channel==0?0:3)+j]=channel==4 && j==1 ? 1-v : v;
                }
            }
        }
        int[] triangles=new int[idx.limit()/width];
        int size=0;
        m=PART.matcher(s);
        while(m.find()) {
            if(!m.group(3).equals("0")) continue;
            idx.position(Integer.parseInt(m.group(1)));
            int count=Integer.parseInt(m.group(2)), base=Integer.parseInt(m.group(4));
            if(count%3!=0) throw new IOException("Incomplete triangle");
            for(int i=0;i<count;i++) {
                int v=base+(width==2 ? idx.getShort()&65535 : idx.getInt());
                if(v<0 || v>=n) throw new IOException("Invalid vertex index");
                triangles[size++]=v;
            }
        }
        if(size==0) throw new IOException("No triangles");
        indices=Arrays.copyOf(triangles,size);
    }

    public interface VertexSink { void vertex(float x,float y,float z,float u,float v); }

    /** Vertex animation cache from tools/unity_skin.py, time in seconds. */
    public final class Clip {
        private final float[][] frames;
        public final float duration;
        public Clip(InputStream input) throws IOException {
            DataInputStream in=new DataInputStream(new BufferedInputStream(input));
            int n=in.readInt(), count=in.readInt();
            duration=in.readFloat();
            if(n!=vertices.length/5 || count<1 || (long)n*count>8000000 || !(duration>0))
                throw new IOException("Invalid animation");
            frames=new float[count][3*n];
            for(float[] frame:frames)for(int i=0;i<frame.length;i++)frame[i]=in.readFloat();
        }
        public void triangles(float seconds,VertexSink sink) {
            float t=Math.max(0,seconds)%duration/duration*(frames.length-1);
            float[] a=frames[(int)t], b=frames[Math.min((int)t+1,frames.length-1)];
            float f=t-(int)t,g=1-f;
            for(int index:indices) {
                int i=index*3,j=index*5;
                sink.vertex(a[i]*g+b[i]*f,a[i+1]*g+b[i+1]*f,a[i+2]*g+b[i+2]*f,vertices[j+3],vertices[j+4]);
            }
        }
    }

    public void triangles(VertexSink sink) {
        for(int index:indices) {
            int i=index*5;
            sink.vertex(vertices[i],vertices[i+1],vertices[i+2],vertices[i+3],vertices[i+4]);
        }
    }
}

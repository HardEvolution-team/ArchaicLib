package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.model.UnityMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.lwjgl.opengl.GL11;

/** A static Unity mesh, centred at the origin and scaled to unit longest side. */
public final class UnityProp {
    private final UnityMesh mesh;
    private final ResourceLocation texture;
    private final double x,y,z,scale;

    public UnityProp(ResourceLocation model, ResourceLocation texture) {
        this.texture = texture;
        try (var resource = Minecraft.getMinecraft().getResourceManager().getResource(model)) {
            mesh = UnityMesh.read(resource.getInputStream());
        } catch (IOException e) { throw new UncheckedIOException(model.toString(),e); }
        double[] lo = {Double.MAX_VALUE,Double.MAX_VALUE,Double.MAX_VALUE};
        double[] hi = {-Double.MAX_VALUE,-Double.MAX_VALUE,-Double.MAX_VALUE};
        mesh.triangles((a,b,c,u,v) -> {
            lo[0]=Math.min(lo[0],a); lo[1]=Math.min(lo[1],b); lo[2]=Math.min(lo[2],c);
            hi[0]=Math.max(hi[0],a); hi[1]=Math.max(hi[1],b); hi[2]=Math.max(hi[2],c);
        });
        x=(lo[0]+hi[0])/2; y=(lo[1]+hi[1])/2; z=(lo[2]+hi[2])/2;
        scale=1/Math.max(1e-8, Math.max(hi[0]-lo[0],Math.max(hi[1]-lo[1],hi[2]-lo[2])));
    }

    public void draw() {
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        Tessellator t = Tessellator.getInstance();
        BufferBuilder buffer = t.getBuffer();
        buffer.begin(GL11.GL_TRIANGLES,DefaultVertexFormats.POSITION_TEX);
        mesh.triangles((a,b,c,u,v) -> buffer.pos((a-x)*scale,(b-y)*scale,(c-z)*scale).tex(u,v).endVertex());
        t.draw();
    }
}

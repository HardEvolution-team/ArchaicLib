package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * Immediate triangle output for CPU-skinned / procedurally deformed meshes (the 1.12 stand-in for
 * 1.17+ {@code VertexConsumer.vertex(...)} loops): positions and normals in current GL space, so the caller's
 * modelview (entity translate) applies and fixed-function lighting/lightmap/overlay work as for any entity model.
 */
@SideOnly(Side.CLIENT)
public final class MeshEmitter {
    private MeshEmitter() {}

    /** Triangles {@code idx} over skinned {@code pos}/{@code nrm} (xyz) with {@code uv}; {@code keep} filters by triangle (null = all). */
    public static void triangles(float[] pos, float[] nrm, float[] uv, int[] idx, float r, float g, float b, float a, TriFilter keep) {
        BufferBuilder bb = Tessellator.getInstance().getBuffer();
        bb.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
        for (int i = 0; i < idx.length; i += 3) {
            if (keep != null && !keep.keep(i / 3)) continue;
            for (int c = 0; c < 3; c++) {
                int v = idx[i + c];
                bb.pos(pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2]).tex(uv[v * 2], uv[v * 2 + 1]).color(r, g, b, a)
                        .normal(nrm[v * 3], nrm[v * 3 + 1], nrm[v * 3 + 2]).endVertex();
            }
        }
        Tessellator.getInstance().draw();
    }

    /** Same, but UVs come from {@code uvFn} per (triangle, corner, vertex) - for projected/tiling overlays. */
    public static void trianglesUv(float[] pos, float[] nrm, int[] idx, float r, float g, float b, float a, TriFilter keep, UvFn uvFn) {
        BufferBuilder bb = Tessellator.getInstance().getBuffer();
        bb.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
        float[] uv = new float[2];
        for (int i = 0; i < idx.length; i += 3) {
            if (keep != null && !keep.keep(i / 3)) continue;
            for (int c = 0; c < 3; c++) {
                int v = idx[i + c];
                uvFn.uv(i / 3, c, v, uv);
                bb.pos(pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2]).tex(uv[0], uv[1]).color(r, g, b, a)
                        .normal(nrm[v * 3], nrm[v * 3 + 1], nrm[v * 3 + 2]).endVertex();
            }
        }
        Tessellator.getInstance().draw();
    }

    /** Position, uv, colour, lightmap, normal: like 1.17+ entity vertices, for meshes that span many blocks. */
    public static final net.minecraft.client.renderer.vertex.VertexFormat LIT = new net.minecraft.client.renderer.vertex.VertexFormat()
            .addElement(DefaultVertexFormats.POSITION_3F).addElement(DefaultVertexFormats.TEX_2F)
            .addElement(DefaultVertexFormats.COLOR_4UB).addElement(DefaultVertexFormats.TEX_2S)
            .addElement(DefaultVertexFormats.NORMAL_3B).addElement(DefaultVertexFormats.PADDING_1B);

    /**
     * Triangles with a per-vertex packed light ({@code World.getCombinedLight} value, 1.17 {@code LevelRenderer.getLightColor}):
     * {@code light[lightOf[v]]}. Pass {@code lightOf == null} to index {@code light} by vertex directly.
     */
    public static void trianglesLit(float[] pos, float[] nrm, float[] uv, int[] idx, float r, float g, float b, float a, int[] light, int[] lightOf) {
        BufferBuilder bb = Tessellator.getInstance().getBuffer();
        bb.begin(GL11.GL_TRIANGLES, LIT);
        for (int i = 0; i < idx.length; i++) {
            int v = idx[i];
            int l = light[lightOf == null ? v : lightOf[v]];
            bb.pos(pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2]).tex(uv[v * 2], uv[v * 2 + 1]).color(r, g, b, a)
                    .lightmap(l >> 16 & 65535, l & 65535).normal(nrm[v * 3], nrm[v * 3 + 1], nrm[v * 3 + 2]).endVertex();
        }
        Tessellator.getInstance().draw();
    }

    public interface TriFilter { boolean keep(int tri); }

    public interface UvFn { void uv(int tri, int corner, int vertex, float[] out); }
}

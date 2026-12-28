/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics.client;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import org.lwjgl.opengl.GL11;

import java.util.*;

/** Baked models as display lists with real normals, so a turning part is lit by its present position. */
public final class RotorMesh {
    private RotorMesh() {}
    private static final Map<IBakedModel, Integer> LISTS = new IdentityHashMap<>();

    static void clear() {
        for (int l : LISTS.values()) GLAllocation.deleteDisplayLists(l);
        LISTS.clear();
        RotorBatch.clear();
    }

    public static void draw(IBakedModel m, IBlockState s) {
        if (m == null) return;
        if (com.electrifiedded.archaiclib.modern.client.Pose.soft()) { RotorBatch.add(m, s); return; }
        Integer l = LISTS.get(m);
        if (l == null) LISTS.put(m, l = compile(m, s));
        GlStateManager.callList(l);
    }

    /** the quads: place, texture, normal and colour (as a whole number, RGBA) of each corner, 9 numbers */
    static float[] corners(IBakedModel m, IBlockState s) {
        List<BakedQuad> quads = new ArrayList<>(m.getQuads(s, null, 0));
        for (EnumFacing f : EnumFacing.VALUES) quads.addAll(m.getQuads(s, f, 0));
        return corners(quads, null);
    }

    /** @param tints colours by tint index, multiplied with those of the corners as items have it; null = all white */
    static float[] corners(List<BakedQuad> quads, Map<Integer, Integer> tints) {
        float[] out = new float[quads.size() * 4 * RotorBatch.CORNER], p = new float[12];
        int at = 0;
        for (BakedQuad q : quads) {
            int[] d = q.getVertexData();
            int n = q.getFormat().getIntegerSize(), uv = q.getFormat().getUvOffsetById(0) / 4;
            for (int v = 0; v < 4; v++) for (int c = 0; c < 3; c++) p[v * 3 + c] = Float.intBitsToFloat(d[v * n + c]);
            // normal = product of the diagonals
            float ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2], bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-7f) continue;
            int col = tints != null && q.getFormat().hasColor() ? q.getFormat().getColorOffset() / 4 : -1;
            int tint = tints != null && q.hasTintIndex() ? tints.getOrDefault(q.getTintIndex(), -1) : -1;
            for (int v = 0; v < 4; v++) {
                for (int c = 0; c < 3; c++) out[at++] = p[v * 3 + c];
                out[at++] = Float.intBitsToFloat(d[v * n + uv]);
                out[at++] = Float.intBitsToFloat(d[v * n + uv + 1]);
                out[at++] = nx / len;
                out[at++] = ny / len;
                out[at++] = nz / len;
                out[at++] = Float.intBitsToFloat(tinted(col < 0 ? -1 : d[v * n + col], tint));
            }
        }
        return Arrays.copyOf(out, at);
    }

    /** @param c RGBA from the low byte on. @param t 0xAARRGGBB */
    private static int tinted(int c, int t) {
        if (t == -1) return c;
        return (c & 255) * (t >> 16 & 255) / 255 | (c >> 8 & 255) * (t >> 8 & 255) / 255 << 8 | (c >> 16 & 255) * (t & 255) / 255 << 16 | (c >>> 24) * (t >>> 24) / 255 << 24;
    }

    private static int compile(IBakedModel m, IBlockState s) {
        float[] c = corners(m, s);
        int list = GLAllocation.generateDisplayLists(1);
        GlStateManager.glNewList(list, GL11.GL_COMPILE);
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.OLDMODEL_POSITION_TEX_NORMAL);
        for (int i = 0; i < c.length; i += RotorBatch.CORNER) b.pos(c[i], c[i + 1], c[i + 2]).tex(c[i + 3], c[i + 4]).normal(c[i + 5], c[i + 6], c[i + 7]).endVertex();
        Tessellator.getInstance().draw();
        GlStateManager.glEndList();
        return list;
    }
}

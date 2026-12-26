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
    }

    public static void draw(IBakedModel m, IBlockState s) {
        if (m == null) return;
        Integer l = LISTS.get(m);
        if (l == null) LISTS.put(m, l = compile(m, s));
        GlStateManager.callList(l);
    }

    private static int compile(IBakedModel m, IBlockState s) {
        List<BakedQuad> quads = new ArrayList<>(m.getQuads(s, null, 0));
        for (EnumFacing f : EnumFacing.VALUES) quads.addAll(m.getQuads(s, f, 0));
        int list = GLAllocation.generateDisplayLists(1);
        GlStateManager.glNewList(list, GL11.GL_COMPILE);
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.OLDMODEL_POSITION_TEX_NORMAL);
        float[] p = new float[12];
        for (BakedQuad q : quads) {
            int[] d = q.getVertexData();
            int n = q.getFormat().getIntegerSize(), uv = q.getFormat().getUvOffsetById(0) / 4;
            for (int v = 0; v < 4; v++) for (int c = 0; c < 3; c++) p[v * 3 + c] = Float.intBitsToFloat(d[v * n + c]);
            // normal = product of the diagonals
            float ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2], bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-7f) continue;
            for (int v = 0; v < 4; v++)
                b.pos(p[v * 3], p[v * 3 + 1], p[v * 3 + 2]).tex(Float.intBitsToFloat(d[v * n + uv]), Float.intBitsToFloat(d[v * n + uv + 1])).normal(nx / len, ny / len, nz / len).endVertex();
        }
        Tessellator.getInstance().draw();
        GlStateManager.glEndList();
        return list;
    }
}

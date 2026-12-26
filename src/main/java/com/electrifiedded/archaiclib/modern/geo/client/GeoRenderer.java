package com.electrifiedded.archaiclib.modern.geo.client;

import com.electrifiedded.archaiclib.modern.geo.GeoAnimator;
import com.electrifiedded.archaiclib.modern.geo.GeoModel;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * Draws a {@link GeoModel} in the current GL matrix, units = blocks (pixels / 16), y up,
 * GeckoLib transform order per bone: animated position, pivot, rotate Z/Y/X, scale, back from pivot.
 * Each bone's cubes are one display list compiled on first use.
 */
@SideOnly(Side.CLIENT)
public final class GeoRenderer {
    private GeoRenderer() {}

    private static final class Lists { int base, count; }

    public static void render(GeoModel model, GeoAnimator.Pose pose) {
        Lists l = lists(model);
        GlStateManager.pushMatrix();
        GlStateManager.scale(1 / 16f, 1 / 16f, 1 / 16f);
        for (int r : model.roots) bone(model, l, pose, r);
        GlStateManager.popMatrix();
    }

    /** draws in the space of a vanilla ModelBase (Y down, 24 px = the floor), e.g. inside ModelBase.render; no culling */
    public static void renderInModelSpace(GeoModel model, GeoAnimator.Pose pose) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 1.5f, 0);
        GlStateManager.scale(-1, -1, 1);
        GlStateManager.disableCull();
        render(model, pose);
        GlStateManager.enableCull();
        GlStateManager.popMatrix();
    }

    private static void bone(GeoModel m, Lists l, GeoAnimator.Pose pose, int bi) {
        GeoModel.Bone b = m.bones[bi];
        float[] v = pose == null ? null : pose.v;
        boolean hidden = pose != null ? pose.hidden[bi] : b.hiddenByDefault;
        float rx = b.rotX, ry = b.rotY, rz = b.rotZ, px = 0, py = 0, pz = 0, sx = 1, sy = 1, sz = 1;
        if (v != null && v.length > bi * 9 + 8) {
            int o = bi * 9;
            rx += v[o]; ry += v[o + 1]; rz += v[o + 2];
            px = v[o + 3]; py = v[o + 4]; pz = v[o + 5];
            sx = v[o + 6]; sy = v[o + 7]; sz = v[o + 8];
        }
        if (sx == 0 && sy == 0 && sz == 0) return;
        GlStateManager.pushMatrix();
        if (px != 0 || py != 0 || pz != 0) GlStateManager.translate(-px, py, pz);
        GlStateManager.translate(b.pivotX, b.pivotY, b.pivotZ);
        if (rz != 0) GlStateManager.rotate((float) Math.toDegrees(rz), 0, 0, 1);
        if (ry != 0) GlStateManager.rotate((float) Math.toDegrees(ry), 0, 1, 0);
        if (rx != 0) GlStateManager.rotate((float) Math.toDegrees(rx), 1, 0, 0);
        if (sx != 1 || sy != 1 || sz != 1) GlStateManager.scale(sx, sy, sz);
        GlStateManager.translate(-b.pivotX, -b.pivotY, -b.pivotZ);
        if (!hidden && b.quadCount > 0) GlStateManager.callList(l.base + bi);
        for (int c : b.children) bone(m, l, pose, c);
        GlStateManager.popMatrix();
    }

    /** compiles the display lists now (warmup) */
    static void warm(GeoModel m) { lists(m); }

    private static Lists lists(GeoModel m) {
        if (m.renderCache instanceof Lists) return (Lists) m.renderCache;
        Lists l = new Lists();
        l.count = m.bones.length;
        l.base = GLAllocation.generateDisplayLists(Math.max(1, l.count));
        for (int i = 0; i < m.bones.length; i++) {
            GeoModel.Bone b = m.bones[i];
            GlStateManager.glNewList(l.base + i, GL11.GL_COMPILE);
            if (b.quadCount > 0) {
                BufferBuilder buf = Tessellator.getInstance().getBuffer();
                buf.begin(GL11.GL_QUADS, DefaultVertexFormats.OLDMODEL_POSITION_TEX_NORMAL);
                float[] q = b.quads;
                for (int k = 0; k < b.quadCount; k++) {
                    int o = k * GeoModel.QUAD_FLOATS;
                    float nx = q[o + 20], ny = q[o + 21], nz = q[o + 22];
                    for (int vtx = 0; vtx < 4; vtx++) {
                        int p = o + vtx * 5;
                        buf.pos(q[p], q[p + 1], q[p + 2]).tex(q[p + 3], q[p + 4]).normal(nx, ny, nz).endVertex();
                    }
                }
                Tessellator.getInstance().draw();
            }
            GlStateManager.glEndList();
        }
        m.renderCache = l;
        return l;
    }

    static void release(GeoModel m) {
        if (m.renderCache instanceof Lists) {
            Lists l = (Lists) m.renderCache;
            GLAllocation.deleteDisplayLists(l.base, Math.max(1, l.count));
            m.renderCache = null;
        }
    }
}

/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import org.lwjgl.opengl.GL11;

import java.util.*;

/** Lines in the scene. They stay as long as they are asked for each tick, then they fade. */
public final class Outliner {
    private static final int FADE = 8;
    private static final class Shape { AxisAlignedBB box, before, target; Vec3d from, to; List<AxisAlignedBB> bars; Set<BlockPos> made; int color, idle; float width; }
    private final Map<Object, Shape> shapes = new LinkedHashMap<>();

    private Shape shape(Object slot, int color, float width) { Shape s = shapes.computeIfAbsent(slot, k -> new Shape()); s.color = color; s.width = width; s.idle = -1; return s; }
    /** goes over to a new size by itself */
    public void box(Object slot, AxisAlignedBB b, int color, float width) {
        Shape s = shape(slot, color, width);
        s.target = b;
        if (s.box == null) s.box = s.before = b;
    }
    public void line(Object slot, Vec3d a, Vec3d b, int color, float width) { Shape s = shape(slot, color, width); s.from = a; s.to = b; }
    void cluster(Object slot, Set<BlockPos> all, int color, float width) {
        Shape s = shape(slot, color, width);
        if (all.equals(s.made)) return;
        s.made = new HashSet<>(all);
        s.bars = edges(all);
    }

    void tick() {
        for (Iterator<Shape> i = shapes.values().iterator(); i.hasNext(); ) {
            Shape s = i.next();
            if (++s.idle > FADE) { i.remove(); continue; }
            if (s.box == null) continue;
            s.before = s.box;
            AxisAlignedBB a = s.box, b = s.target;
            double k = .5;
            s.box = new AxisAlignedBB(a.minX + (b.minX - a.minX) * k, a.minY + (b.minY - a.minY) * k, a.minZ + (b.minZ - a.minZ) * k, a.maxX + (b.maxX - a.maxX) * k, a.maxY + (b.maxY - a.maxY) * k, a.maxZ + (b.maxZ - a.maxZ) * k);
        }
    }
    void clear() { shapes.clear(); }

    /** edges at which the outside of the blocks turns */
    private static List<AxisAlignedBB> edges(Set<BlockPos> all) {
        List<AxisAlignedBB> l = new ArrayList<>();
        Set<List<Object>> seen = new HashSet<>();
        for (BlockPos p : all) for (EnumFacing.Axis a : EnumFacing.Axis.values()) for (int i = 0; i < 4; i++) {
            BlockPos u = a == EnumFacing.Axis.X ? new BlockPos(0, 1, 0) : new BlockPos(1, 0, 0), v = a == EnumFacing.Axis.Z ? new BlockPos(0, 1, 0) : new BlockPos(0, 0, 1);
            BlockPos c = p.add((i & 1) == 0 ? BlockPos.ORIGIN : u).add((i & 2) == 0 ? BlockPos.ORIGIN : v);
            if (!seen.add(Arrays.asList(a, c))) continue;
            boolean q = all.contains(c), r = all.contains(c.subtract(u)), s = all.contains(c.subtract(v)), t = all.contains(c.subtract(u).subtract(v));
            int n = (q ? 1 : 0) + (r ? 1 : 0) + (s ? 1 : 0) + (t ? 1 : 0);
            if (n == 0 || n == 4 || n == 2 && q != t) continue;
            BlockPos e = c.offset(EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE, a));
            l.add(new AxisAlignedBB(c.getX(), c.getY(), c.getZ(), e.getX(), e.getY(), e.getZ()));
        }
        return l;
    }

    // ---- drawing ----

    void draw(float partial) {
        if (shapes.isEmpty()) return;
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableCull();
        for (Shape s : shapes.values()) {
            float fade = s.idle <= 0 ? 1 : MathHelper.clamp(1 - (s.idle + partial) / FADE, 0, 1), w = s.width / 2;
            int c = s.color & 0xffffff | (int) (fade * fade * 255) << 24;
            if (c >>> 24 < 8) continue;
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            if (s.box != null) {
                AxisAlignedBB o = s.before, n = s.box;
                double x = mix(o.minX, n.minX, partial), y = mix(o.minY, n.minY, partial), z = mix(o.minZ, n.minZ, partial), X = mix(o.maxX, n.maxX, partial), Y = mix(o.maxY, n.maxY, partial), Z = mix(o.maxZ, n.maxZ, partial);
                for (int i = 0; i < 4; i++) {
                    double p = (i & 1) == 0 ? y : Y, q = (i & 2) == 0 ? z : Z, r = (i & 1) == 0 ? x : X;
                    bar(b, x, p, q, X, p, q, w, c);
                    bar(b, r, y, q, r, Y, q, w, c);
                    bar(b, r, (i & 2) == 0 ? y : Y, z, r, (i & 2) == 0 ? y : Y, Z, w, c);
                }
            }
            if (s.bars != null) for (AxisAlignedBB a : s.bars) bar(b, a.minX, a.minY, a.minZ, a.maxX, a.maxY, a.maxZ, w, c);
            if (s.from != null) slanted(b, s.from, s.to, w, c);
            Tessellator.getInstance().draw();
        }
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
    }
    private static double mix(double a, double b, float p) { return a + (b - a) * p; }
    private static void bar(BufferBuilder b, double x, double y, double z, double X, double Y, double Z, float w, int c) {
        x -= w; y -= w; z -= w; X += w; Y += w; Z += w;
        Vec3d[] v = new Vec3d[8];
        for (int i = 0; i < 8; i++) v[i] = new Vec3d((i & 1) == 0 ? x : X, (i & 2) == 0 ? y : Y, (i & 4) == 0 ? z : Z);
        solid(b, v, c);
    }
    private static final int[] SIDES = {0, 1, 5, 4, 2, 6, 7, 3, 0, 2, 3, 1, 4, 5, 7, 6, 0, 4, 6, 2, 1, 3, 7, 5};
    private static void solid(BufferBuilder b, Vec3d[] v, int c) { for (int i : SIDES) b.pos(v[i].x, v[i].y, v[i].z).color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex(); }
    private static void slanted(BufferBuilder b, Vec3d from, Vec3d to, float w, int c) {
        Vec3d d = to.subtract(from);
        if (d.lengthSquared() < 1e-6) return;
        d = d.normalize();
        Vec3d u = d.crossProduct(Math.abs(d.y) > .9 ? new Vec3d(1, 0, 0) : new Vec3d(0, 1, 0)).normalize().scale(w), n = d.crossProduct(u.normalize()).scale(w);
        Vec3d[] v = new Vec3d[8];
        for (int i = 0; i < 8; i++) v[i] = ((i & 4) == 0 ? from : to).add((i & 1) == 0 ? u : u.scale(-1)).add((i & 2) == 0 ? n : n.scale(-1));
        solid(b, v, c);
    }
}

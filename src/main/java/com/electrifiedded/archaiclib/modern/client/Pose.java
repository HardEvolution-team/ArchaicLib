package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.kinetics.client.RotorBatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing.Axis;

import java.nio.FloatBuffer;

/**
 * The matrix for the parts of a tile, with the method names of GlStateManager. While {@link RotorBatch} collects, it is a
 * matrix in memory and the parts drawn with it are put into the batch; otherwise every call goes to GL. So one renderer
 * serves both. What cannot be collected (fluids, text) goes into {@link #direct}.
 */
public final class Pose {
    private Pose() {}
    private static boolean soft;
    /** rows of 3 x 4 numbers, one matrix after the other */
    private static float[] all = new float[12 * 16];
    private static int at;
    private static int color = -1;
    private static boolean unlit;
    private static float moveU, moveV;
    private static final FloatBuffer GL = org.lwjgl.BufferUtils.createFloatBuffer(16);

    /** whether the parts are being collected; GL must not be touched then */
    public static boolean soft() { return soft; }

    /** the corner of a block as seen from the camera; {@link #end} has to follow (finally) */
    public static void begin(double x, double y, double z) {
        soft = RotorBatch.active();
        if (!soft) { GlStateManager.pushMatrix(); GlStateManager.translate(x, y, z); return; }
        at = 0;
        color = -1;
        unlit = false;
        moveU = moveV = 0;
        float[] m = all;
        m[0] = m[5] = m[10] = 1;
        m[1] = m[2] = m[4] = m[6] = m[8] = m[9] = 0;
        m[3] = (float) x; m[7] = (float) y; m[11] = (float) z;
    }
    public static void end() { if (soft) soft = false; else GlStateManager.popMatrix(); }

    public static void pushMatrix() {
        if (!soft) { GlStateManager.pushMatrix(); return; }
        if (at + 24 > all.length) all = java.util.Arrays.copyOf(all, all.length * 2);
        System.arraycopy(all, at, all, at + 12, 12);
        at += 12;
    }
    public static void popMatrix() { if (soft) at -= 12; else GlStateManager.popMatrix(); }

    public static void translate(double x, double y, double z) {
        if (!soft) { GlStateManager.translate(x, y, z); return; }
        float[] m = all;
        for (int i = at; i < at + 12; i += 4) m[i + 3] += (float) (m[i] * x + m[i + 1] * y + m[i + 2] * z);
    }
    public static void scale(double x, double y, double z) {
        if (!soft) { GlStateManager.scale(x, y, z); return; }
        float[] m = all;
        for (int i = at; i < at + 12; i += 4) { m[i] *= (float) x; m[i + 1] *= (float) y; m[i + 2] *= (float) z; }
    }
    public static void rotate(float degrees, float x, float y, float z) {
        if (!soft) { GlStateManager.rotate(degrees, x, y, z); return; }
        if (degrees == 0) return;
        double w = Math.toRadians(degrees);
        float c = (float) Math.cos(w), s = (float) Math.sin(w);
        if (y == 0 && z == 0) { if (x != 0) turn(1, 2, c, x < 0 ? -s : s); }
        else if (x == 0 && z == 0) turn(2, 0, c, y < 0 ? -s : s);
        else if (x == 0 && y == 0) turn(0, 1, c, z < 0 ? -s : s);
        else {
            float l = (float) Math.sqrt(x * x + y * y + z * z), d = 1 - c;
            x /= l; y /= l; z /= l;
            times(x * x * d + c, x * y * d - z * s, x * z * d + y * s, 0, y * x * d + z * s, y * y * d + c, y * z * d - x * s, 0, x * z * d - y * s, y * z * d + x * s, z * z * d + c, 0);
        }
    }
    /** column a goes towards column b */
    private static void turn(int a, int b, float c, float s) {
        float[] m = all;
        for (int i = at; i < at + 12; i += 4) {
            float p = m[i + a], q = m[i + b];
            m[i + a] = p * c + q * s;
            m[i + b] = q * c - p * s;
        }
    }
    private static void times(float a, float b, float c, float d, float e, float f, float g, float h, float i, float j, float k, float l) {
        float[] m = all;
        for (int n = at; n < at + 12; n += 4) {
            float x = m[n], y = m[n + 1], z = m[n + 2];
            m[n] = x * a + y * e + z * i;
            m[n + 1] = x * b + y * f + z * j;
            m[n + 2] = x * c + y * g + z * k;
            m[n + 3] += x * d + y * h + z * l;
        }
    }
    public static void multiply(javax.vecmath.Matrix4f m) {
        if (soft) times(m.m00, m.m01, m.m02, m.m03, m.m10, m.m11, m.m12, m.m13, m.m20, m.m21, m.m22, m.m23);
        else net.minecraftforge.client.ForgeHooksClient.multiplyCurrentGlMatrix(new javax.vecmath.Matrix4f(m));
    }

    public static void color(float r, float g, float b, float a) {
        if (soft) color = (int) (a * 255) << 24 | (int) (b * 255) << 16 | (int) (g * 255) << 8 | (int) (r * 255);
        else GlStateManager.color(r, g, b, a);
    }
    public static void disableLighting() { if (soft) unlit = true; else GlStateManager.disableLighting(); }
    public static void enableLighting() { if (soft) unlit = false; else GlStateManager.enableLighting(); }
    /** the batch does this by itself */
    public static void enableRescaleNormal() { if (!soft) GlStateManager.enableRescaleNormal(); }
    public static void disableRescaleNormal() { if (!soft) GlStateManager.disableRescaleNormal(); }
    /** light of the sun on the parts; the batch does this by itself */
    public static void shade() { if (!soft) net.minecraft.client.renderer.RenderHelper.enableStandardItemLighting(); }

    /** what is drawn in here has its texture moved on the atlas */
    public static void moved(double u, double v, Runnable draw) {
        if (soft) {
            float a = moveU, b = moveV;
            moveU += (float) u; moveV += (float) v;
            draw.run();
            moveU = a; moveV = b;
            return;
        }
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate(u, v, 0);
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_MODELVIEW);
        draw.run();
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_TEXTURE);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(org.lwjgl.opengl.GL11.GL_MODELVIEW);
    }

    /** the present matrix in GL, for what draws by itself */
    public static void direct(Runnable draw) {
        if (!soft) { draw.run(); return; }
        float[] m = all;
        int o = at;
        GL.clear();
        for (int c = 0; c < 4; c++) { for (int r = 0; r < 12; r += 4) GL.put(m[o + r + c]); GL.put(c == 3 ? 1 : 0); }
        GL.flip();
        RotorBatch.realState();
        GlStateManager.pushMatrix();
        GlStateManager.multMatrix(GL);
        soft = false;
        try { draw.run(); } finally {
            soft = true;
            GlStateManager.popMatrix();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    /** an item as RenderItem draws it */
    public static void item(ItemStack s, TransformType t) {
        if (s.isEmpty() || soft && RotorBatch.item(s, t)) return;
        direct(() -> Minecraft.getMinecraft().getRenderItem().renderItem(s, t));
    }

    /** for the batch: the matrix {@link #at()}, colour, light and texture shift of the next part */
    public static float[] matrix() { return all; }
    public static int at() { return at; }
    public static int color() { return color; }
    public static boolean unlit() { return unlit; }
    public static float moveU() { return moveU; }
    public static float moveV() { return moveV; }
}

/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics.client;

import com.electrifiedded.archaiclib.modern.client.*;
import com.electrifiedded.archaiclib.modern.kinetics.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.BlockPos;

/**
 * Draws the turning parts of a tile. By default the whole block model turns ({@link BlockKinetic#turning()}); subclasses
 * override {@link #parts} and call {@link #turn} for each part.
 */
public class KineticRenderer<T extends TileKinetic> extends TileEntitySpecialRenderer<T> implements BatchedTiles {
    /** whether a subclass has its own {@link #extras} */
    private final boolean more = overrides(getClass());
    public KineticRenderer() { KineticClock.install(); }

    private static boolean overrides(Class<?> c) {
        for (; c != KineticRenderer.class; c = c.getSuperclass())
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) if (m.getName().equals("extras") && m.getParameterCount() == 6) return true;
        return false;
    }

    @Override
    public final void render(T t, double x, double y, double z, float partial, int destroyStage, float alpha) {
        IBlockState s = t.rotorState();
        if (!(s.getBlock() instanceof IRotor)) return;
        shiftX = shiftY = shiftZ = 0;
        boolean soft = batched() && RotorBatch.active();
        if (soft) {
            Pose.begin(x, y, z);
            try { flash(t); parts(t, s, partial); } finally { Pose.end(); }
            if (more && !quietExtras()) RotorBatch.realState();
        } else {
            bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
            rendererDispatcher.renderEngine.getTexture(TextureMap.LOCATION_BLOCKS_TEXTURE).setBlurMipmap(false, false);
            GlStateManager.color(1, 1, 1, 1);
            flash(t);
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            parts(t, s, partial);
            GlStateManager.popMatrix();
            GlStateManager.color(1, 1, 1, 1);
            rendererDispatcher.renderEngine.getTexture(TextureMap.LOCATION_BLOCKS_TEXTURE).restoreLastBlurMipmap();
        }
        if (more) extras(t, s, x, y, z, partial);
    }

    /** red after overstress, green after recovery */
    private static void flash(TileKinetic t) {
        if (t.stressFlash == 0) return;
        float f = Math.abs(t.stressFlash);
        Pose.color(t.stressFlash > 0 ? 1 : 1 - f, t.stressFlash > 0 ? 1 - f : 1, t.stressFlash > 0 ? 1 - f : 1 - f * .5f, 1);
    }

    /**
     * True if {@link #parts} draws with {@link #turn}, {@link #place}, {@link #shift} and {@link Pose} only and does not
     * touch GL itself: then the parts of all such tiles are drawn together, which is many times faster. A subclass has to
     * say it anew.
     */
    protected boolean batched() { return getClass() == KineticRenderer.class; }
    @Override public final boolean drawsInBatch() { return batched(); }
    /** the same for {@link #extras}, between {@link Pose#begin} and {@link Pose#end} */
    protected boolean quietExtras() { return false; }

    private static float shiftX, shiftY, shiftZ;

    /** moves the following parts of this tile, in place of a translation */
    protected static void shift(double x, double y, double z) { shiftX += (float) x; shiftY += (float) y; shiftZ += (float) z; }

    protected void parts(T t, IBlockState s, float partial) {
        Axis a = ((IRotor) s.getBlock()).rotorAxis(s);
        turn(stateModel(s), s, a, angle(t, s, a, 1, partial), null, false);
    }

    /** items and other things that do not turn; the matrix is not moved to the tile */
    protected void extras(T t, IBlockState s, double x, double y, double z, float partial) {}

    protected static IBakedModel stateModel(IBlockState s) { return Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(s); }

    /** degrees; {@code factor} = speed of this end against the tile */
    protected static double angle(TileKinetic t, IBlockState s, Axis a, float factor, float partial) {
        return KineticClock.time(partial) * TileKinetic.degreesPerTick(t.speed()) * factor % 360 + offset(s, a, t.getPos());
    }

    /** neighbouring cogwheels stand half a tooth apart */
    public static float offset(IBlockState s, Axis a, BlockPos p) {
        return shifted(a, p) ? 22.5f : IRotor.cogOf(s) == IRotor.Cog.LARGE ? 11.25f : 0;
    }

    public static boolean shifted(Axis a, BlockPos p) { return ((p.getX() + p.getY() + p.getZ() - IRotor.along(a, p)) & 1) == 0; }

    /**
     * @param face     null = the model is already oriented; else the model is made for south (or, with {@code upright},
     *                 for up) and is turned to this side first
     */
    protected static void turn(IBakedModel m, IBlockState s, Axis a, double degrees, EnumFacing face, boolean upright) {
        if (m == null) return;
        if (!Pose.soft()) {
            // simple turns are cheaper for the driver than a whole matrix
            GlStateManager.pushMatrix();
            GlStateManager.translate(.5f + shiftX, .5f + shiftY, .5f + shiftZ);
            GlStateManager.rotate((float) degrees, a == Axis.X ? 1 : 0, a == Axis.Y ? 1 : 0, a == Axis.Z ? 1 : 0);
            if (face != null) {
                float yaw = face == EnumFacing.NORTH ? 180 : face == EnumFacing.EAST ? 90 : face == EnumFacing.WEST ? -90 : 0;
                float pitch = (face == EnumFacing.UP ? -90 : face == EnumFacing.DOWN ? 90 : 0) + (upright ? 90 : 0);
                if (yaw != 0) GlStateManager.rotate(yaw, 0, 1, 0);
                if (pitch != 0) GlStateManager.rotate(pitch, 1, 0, 0);
            }
            GlStateManager.translate(-.5f, -.5f, -.5f);
            RotorMesh.draw(m, s);
            GlStateManager.popMatrix();
            return;
        }
        float[] r = turned(a, (float) degrees, face, upright);
        RotorBatch.add(m, s, r, r[9] + shiftX, r[10] + shiftY, r[11] + shiftZ, 0, 0);
    }

    // wheels of one speed stand at the same few angles: the turns of this frame are kept
    private static final long[] KEYS = new long[512];
    private static final float[][] TURNS = new float[512][];
    /** three rows, then the shift that keeps the middle of the block in its place */
    private static float[] turned(Axis a, float degrees, EnumFacing face, boolean upright) {
        // never 0
        long key = (long) (1 + a.ordinal() + (face == null ? 0 : 3 * (1 + face.ordinal() * 2 + (upright ? 1 : 0)))) << 32 | Float.floatToRawIntBits(degrees) & 0xFFFFFFFFL;
        int i = (int) (key * 0x9E3779B97F4A7C15L >>> 55);
        float[] r = TURNS[i];
        if (KEYS[i] == key) return r;
        if (r == null) TURNS[i] = r = new float[12];
        KEYS[i] = key;
        spin(r, a, degrees);
        if (face != null) times(r, FACES[face.ordinal()][upright ? 1 : 0]);
        for (int k = 0; k < 3; k++) r[9 + k] = .5f - (r[k * 3] + r[k * 3 + 1] + r[k * 3 + 2]) * .5f;
        return r;
    }

    private static final float[] ROW = new float[3];
    private static final float[][][] FACES = new float[6][2][];
    static {
        for (EnumFacing face : EnumFacing.VALUES) for (int up = 0; up < 2; up++) {
            float[] r = spin(new float[9], Axis.Y, face == EnumFacing.NORTH ? 180 : face == EnumFacing.EAST ? 90 : face == EnumFacing.WEST ? -90 : 0);
            FACES[face.ordinal()][up] = times(r, spin(new float[9], Axis.X, (face == EnumFacing.UP ? -90 : face == EnumFacing.DOWN ? 90 : 0) + up * 90));
        }
    }

    /** fills r (three rows) with a turn around an axis, as GlStateManager.rotate */
    protected static float[] spin(float[] r, Axis a, double degrees) {
        double w = Math.toRadians(degrees);
        float c = (float) Math.cos(w), n = (float) Math.sin(w);
        java.util.Arrays.fill(r, 0, 9, 0);
        int i = a.ordinal(), j = (i + 1) % 3, k = (i + 2) % 3;
        r[i * 4] = 1;
        r[j * 4] = r[k * 4] = c;
        r[k * 3 + j] = n;
        r[j * 3 + k] = -n;
        return r;
    }
    /** r = r * b: b happens first */
    protected static float[] times(float[] r, float[] b) {
        for (int i = 0; i < 9; i += 3) {
            for (int j = 0; j < 3; j++) ROW[j] = r[i] * b[j] + r[i + 1] * b[3 + j] + r[i + 2] * b[6 + j];
            System.arraycopy(ROW, 0, r, i, 3);
        }
        return r;
    }

    private static final java.nio.FloatBuffer MATRIX = org.lwjgl.BufferUtils.createFloatBuffer(16);

    /** a model turned around the middle of the block by r (three rows), its texture moved on the atlas by u and v */
    protected static void place(IBakedModel m, IBlockState s, float[] r, float u, float v) {
        if (m == null) return;
        float x = .5f + shiftX - (r[0] + r[1] + r[2]) * .5f, y = .5f + shiftY - (r[3] + r[4] + r[5]) * .5f, z = .5f + shiftZ - (r[6] + r[7] + r[8]) * .5f;
        if (Pose.soft()) { RotorBatch.add(m, s, r, x, y, z, u, v); return; }
        MATRIX.clear();
        MATRIX.put(r[0]).put(r[3]).put(r[6]).put(0).put(r[1]).put(r[4]).put(r[7]).put(0).put(r[2]).put(r[5]).put(r[8]).put(0).put(x).put(y).put(z).put(1).flip();
        GlStateManager.pushMatrix();
        GlStateManager.multMatrix(MATRIX);
        if (u == 0 && v == 0) RotorMesh.draw(m, s);
        else Pose.moved(u, v, () -> RotorMesh.draw(m, s));
        GlStateManager.popMatrix();
    }
}

package com.electrifiedded.archaiclib.modern.kinetics.client;

import com.electrifiedded.archaiclib.haev.client.shader.ShaderProgram;
import com.electrifiedded.archaiclib.modern.client.BatchedTiles;
import com.electrifiedded.archaiclib.modern.client.Pose;
import com.electrifiedded.archaiclib.modern.kinetics.TileKinetic;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.*;
import java.util.*;

/**
 * Collects the moving parts and the items of all tiles of one pass and draws each model once with all its places
 * (instancing). Works only between {@code preDrawBatch} and {@code drawBatch} of the tile renderer and inside
 * contraptions; everywhere else, or where the shader does not run, {@link Pose} draws part by part.
 */
public final class RotorBatch {
    private RotorBatch() {}
    /** can be switched off with -Darchaiclib.rotorBatch=false */
    public static boolean on = !"false".equals(System.getProperty("archaiclib.rotorBatch"));
    /** matrix (3 rows of 4), texture shift, colour, light; in numbers of 4 bytes */
    private static final int STRIDE = 16;
    /** place, texture, normal, colour */
    static final int CORNER = 9;
    /** attributes: 0-2 of the corner, 3-8 of the place, 9 colour of the corner */
    private static final int FIRST = 3, COUNT = 6, TINT = 9;
    /** added to the light of parts that shine by themselves */
    private static final int UNLIT = 1024;

    static final class Mesh {
        final int buffer, corners;
        int[] places = new int[STRIDE * 16];
        int n;
        Mesh(int buffer, int corners) { this.buffer = buffer; this.corners = corners; }
    }
    private static final Map<IBakedModel, Mesh> MESHES = new IdentityHashMap<>();
    /** the meshes of this pass */
    private static final List<Mesh> USED = new ArrayList<>();
    private static ShaderProgram shader;
    private static int stream;
    private static IntBuffer data = BufferUtils.createIntBuffer(STRIDE * 1024);
    private static boolean active;

    public static boolean active() { return active; }

    /** from the mixin: the tiles of a pass follow. Also around the tiles of anything with a matrix of its own */
    public static void begin() {
        flush();
        if (!on || MinecraftForgeClient.getRenderPass() != 0) return;
        if (shader == null) {
            shader = new ShaderProgram("rotor");
            if (GLContext.getCapabilities().OpenGL33) shader.load();
        }
        // someone else's program (a shadow map, a shader pack) has to see the parts itself
        active = shader.valid() && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == 0;
        if (active) BatchedItems.frame();
    }

    /** after a resource reload */
    static void clear() {
        active = false;
        for (Mesh m : USED) m.n = 0;
        USED.clear();
        for (Mesh m : MESHES.values()) delete(m);
        MESHES.clear();
        BatchedItems.clear();
        if (shader != null) { shader.delete(); shader = null; }
    }
    static void delete(Mesh m) { GL15.glDeleteBuffers(m.buffer); }

    // ---- tiles ----

    private static TileEntitySpecialRenderer<TileEntity> batched(TileEntityRendererDispatcher d, TileEntity t) {
        TileEntitySpecialRenderer<TileEntity> r = d.getRenderer(t);
        return r instanceof BatchedTiles && ((BatchedTiles) r).drawsInBatch() ? r : null;
    }

    /** from the mixin, in place of the dispatcher, which sets up GL for each tile. @return false: not one of ours */
    public static boolean tile(TileEntityRendererDispatcher d, TileEntity t, float partial, int stage) {
        if (!active || stage >= 0 || t.hasFastRenderer()) return false;
        TileEntitySpecialRenderer<TileEntity> r = batched(d, t);
        if (r == null) return false;
        if (t.getDistanceSq(d.entityX, d.entityY, d.entityZ) >= t.getMaxRenderDistanceSquared()) return true;
        BlockPos p = t.getPos();
        World w = d.world;
        int l;
        if (t instanceof TileKinetic) {
            TileKinetic k = (TileKinetic) t;
            // looked up once a tick, not in every frame
            if (k.seenTick != KineticClock.count) {
                if (!w.isBlockLoaded(p, false)) return true;
                k.seen(KineticClock.count, w.getCombinedLight(p, 0));
            }
            l = k.seenLight;
        } else {
            if (!w.isBlockLoaded(p, false)) return true;
            l = w.getCombinedLight(p, 0);
        }
        draw(d, t, p.getX() - TileEntityRendererDispatcher.staticPlayerX, p.getY() - TileEntityRendererDispatcher.staticPlayerY, p.getZ() - TileEntityRendererDispatcher.staticPlayerZ, l, partial, true);
        return true;
    }

    /** a tile at a place of the current matrix, with this light */
    public static void draw(TileEntityRendererDispatcher d, TileEntity t, double x, double y, double z, int light, float partial) { draw(d, t, x, y, z, light, partial, active && batched(d, t) != null); }
    private static void draw(TileEntityRendererDispatcher d, TileEntity t, double x, double y, double z, int light, float partial, boolean quiet) {
        if (quiet) {
            // GL hears of it only if the tile needs it: realState
            OpenGlHelper.lastBrightnessX = light & 0xffff;
            OpenGlHelper.lastBrightnessY = light >>> 16;
        } else {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light & 0xffff, light >>> 16);
            GlStateManager.color(1, 1, 1, 1);
        }
        d.render(t, x, y, z, partial);
    }

    /** GL as a tile renderer expects it */
    public static void realState() {
        RenderHelper.enableStandardItemLighting();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, OpenGlHelper.lastBrightnessX, OpenGlHelper.lastBrightnessY);
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
    }

    // ---- collecting ----

    private static Mesh mesh(IBakedModel model, IBlockState s) {
        Mesh m = MESHES.get(model);
        if (m == null) MESHES.put(model, m = upload(RotorMesh.corners(model, s)));
        return m;
    }

    /** @return where the 16 numbers of a new place start in m.places */
    private static int place(Mesh m) {
        if (m.n == 0) USED.add(m);
        int o = m.n++ * STRIDE;
        if (o == m.places.length) m.places = Arrays.copyOf(m.places, o * 2);
        return o;
    }
    private static void look(int[] d, int o, float u, float v) {
        d[o + 12] = Float.floatToRawIntBits(u + Pose.moveU());
        d[o + 13] = Float.floatToRawIntBits(v + Pose.moveV());
        d[o + 14] = Pose.color();
        d[o + 15] = (int) OpenGlHelper.lastBrightnessX + (Pose.unlit() ? UNLIT : 0) | (int) OpenGlHelper.lastBrightnessY << 16;
    }

    /** at the matrix of {@link Pose} */
    static void add(IBakedModel model, IBlockState s) { add(mesh(model, s)); }
    static void add(Mesh m) {
        if (m.corners == 0) return;
        int o = place(m), at = Pose.at();
        int[] d = m.places;
        float[] p = Pose.matrix();
        for (int i = 0; i < 12; i++) d[o + i] = Float.floatToRawIntBits(p[at + i]);
        look(d, o, 0, 0);
    }

    /** @param r a rotation, three rows; x, y, z: its shift. Both inside the matrix of {@link Pose} */
    static void add(IBakedModel model, IBlockState s, float[] r, float x, float y, float z, float u, float v) {
        Mesh m = mesh(model, s);
        if (m.corners == 0) return;
        int o = place(m), at = Pose.at();
        int[] d = m.places;
        float[] p = Pose.matrix();
        for (int i = 0, q = at; i < 12; i += 4, q += 4) {
            float a = p[q], b = p[q + 1], c = p[q + 2];
            d[o + i] = Float.floatToRawIntBits(a * r[0] + b * r[3] + c * r[6]);
            d[o + i + 1] = Float.floatToRawIntBits(a * r[1] + b * r[4] + c * r[7]);
            d[o + i + 2] = Float.floatToRawIntBits(a * r[2] + b * r[5] + c * r[8]);
            d[o + i + 3] = Float.floatToRawIntBits(a * x + b * y + c * z + p[q + 3]);
        }
        look(d, o, u, v);
    }

    /** an item at the matrix of {@link Pose}. @return false if it has to be drawn in the usual way */
    public static boolean item(ItemStack s, TransformType t) { return active && BatchedItems.add(s, t); }

    static Mesh upload(float[] c) {
        FloatBuffer b = BufferUtils.createFloatBuffer(Math.max(1, c.length));
        b.put(c).flip();
        int id = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, id);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, b, GL15.GL_STATIC_DRAW);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return new Mesh(id, c.length / CORNER);
    }

    // ---- drawing ----

    /** from the mixin: all tiles of the pass have been asked */
    public static void flush() {
        active = false;
        if (USED.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        int all = 0;
        for (Mesh m : USED) all += m.n * STRIDE;
        if (data.capacity() < all) data = BufferUtils.createIntBuffer(Math.max(all, data.capacity() * 2));
        data.clear();
        for (Mesh m : USED) data.put(m.places, 0, m.n * STRIDE);
        data.flip();

        RenderHelper.enableStandardItemLighting();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableTexture2D();
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        mc.getTextureMapBlocks().setBlurMipmap(false, false);
        if (stream == 0) stream = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, stream);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STREAM_DRAW);
        shader.bind();
        shader.set1i("Blocks", 0);
        shader.set1i("Light", 1);
        shader.set1i("FogMode", GL11.glIsEnabled(GL11.GL_FOG) ? GL11.glGetInteger(GL11.GL_FOG_MODE) : 0);
        for (int i = 0; i <= TINT; i++) GL20.glEnableVertexAttribArray(i);
        for (int i = FIRST; i < FIRST + COUNT; i++) GL33.glVertexAttribDivisor(i, 1);
        long from = 0;
        int step = STRIDE * 4, corner = CORNER * 4;
        for (Mesh m : USED) {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, m.buffer);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, corner, 0);
            GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, corner, 12);
            GL20.glVertexAttribPointer(2, 3, GL11.GL_FLOAT, false, corner, 20);
            GL20.glVertexAttribPointer(TINT, 4, GL11.GL_UNSIGNED_BYTE, true, corner, 32);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, stream);
            for (int i = 0; i < 3; i++) GL20.glVertexAttribPointer(FIRST + i, 4, GL11.GL_FLOAT, false, step, from + i * 16);
            GL20.glVertexAttribPointer(FIRST + 3, 2, GL11.GL_FLOAT, false, step, from + 48);
            GL20.glVertexAttribPointer(FIRST + 4, 4, GL11.GL_UNSIGNED_BYTE, true, step, from + 56);
            GL20.glVertexAttribPointer(FIRST + 5, 2, GL11.GL_SHORT, false, step, from + 60);
            GL31.glDrawArraysInstanced(GL11.GL_QUADS, 0, m.corners, m.n);
            from += (long) m.n * step;
            m.n = 0;
        }
        USED.clear();
        for (int i = 0; i <= TINT; i++) { if (i >= FIRST && i < FIRST + COUNT) GL33.glVertexAttribDivisor(i, 0); GL20.glDisableVertexAttribArray(i); }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        ShaderProgram.unbind();
        mc.getTextureMapBlocks().restoreLastBlurMipmap();
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, OpenGlHelper.lastBrightnessX, OpenGlHelper.lastBrightnessY);
    }
}

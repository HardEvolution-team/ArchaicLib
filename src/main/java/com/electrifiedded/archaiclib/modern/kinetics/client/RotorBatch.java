package com.electrifiedded.archaiclib.modern.kinetics.client;

import com.electrifiedded.archaiclib.haev.client.shader.ShaderProgram;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.util.*;

/**
 * Collects the turning parts of all tiles of one pass and draws each model once with all its places (instancing).
 * Works only between {@code preDrawBatch} and {@code drawBatch} of the tile renderer; everywhere else, or where the shader
 * does not run, {@link KineticRenderer} draws part by part as before.
 */
public final class RotorBatch {
    private RotorBatch() {}
    /** can be switched off with -Darchaiclib.rotorBatch=false */
    public static boolean on = !"false".equals(System.getProperty("archaiclib.rotorBatch"));
    /** matrix (3 rows of 4), texture shift, colour, light */
    private static final int STRIDE = 12 * 4 + 2 * 4 + 4 + 4;
    private static final int FIRST = 3, COUNT = 6;

    private static final class Mesh {
        final int buffer, corners;
        ByteBuffer places = BufferUtils.createByteBuffer(STRIDE * 64);
        int n;
        Mesh(int buffer, int corners) { this.buffer = buffer; this.corners = corners; }
    }
    private static final Map<IBakedModel, Mesh> MESHES = new IdentityHashMap<>();
    /** the meshes of this pass */
    private static final List<Mesh> USED = new ArrayList<>();
    private static ShaderProgram shader;
    private static int stream;
    private static boolean active;

    static boolean active() { return active; }

    /** from the mixin: the tiles of a pass follow */
    public static void begin() {
        flush();
        if (!on || MinecraftForgeClient.getRenderPass() != 0) return;
        if (shader == null) {
            shader = new ShaderProgram("rotor");
            if (GLContext.getCapabilities().OpenGL33) shader.load();
        }
        // someone else's program (a shadow map, a shader pack) has to see the parts itself
        active = shader.valid() && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == 0;
    }

    /** after a resource reload */
    static void clear() {
        active = false;
        USED.clear();
        for (Mesh m : MESHES.values()) GL15.glDeleteBuffers(m.buffer);
        MESHES.clear();
        if (shader != null) { shader.delete(); shader = null; }
    }

    /** @param a rotation, three rows; the colour is 0xAABBGGRR */
    static void add(IBakedModel model, net.minecraft.block.state.IBlockState s, float[] a, float x, float y, float z, float u, float v, int color) {
        Mesh m = MESHES.get(model);
        if (m == null) MESHES.put(model, m = upload(RotorMesh.corners(model, s)));
        if (m.corners == 0) return;
        if (m.n == 0) USED.add(m);
        if (m.places.remaining() < STRIDE) {
            ByteBuffer b = BufferUtils.createByteBuffer(m.places.capacity() * 2);
            m.places.flip();
            m.places = b.put(m.places);
        }
        m.places.putFloat(a[0]).putFloat(a[1]).putFloat(a[2]).putFloat(x)
                .putFloat(a[3]).putFloat(a[4]).putFloat(a[5]).putFloat(y)
                .putFloat(a[6]).putFloat(a[7]).putFloat(a[8]).putFloat(z)
                .putFloat(u).putFloat(v).putInt(color)
                .putShort((short) OpenGlHelper.lastBrightnessX).putShort((short) OpenGlHelper.lastBrightnessY);
        m.n++;
    }

    private static Mesh upload(float[] c) {
        ByteBuffer b = BufferUtils.createByteBuffer(c.length * 4);
        b.asFloatBuffer().put(c);
        int id = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, id);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, b, GL15.GL_STATIC_DRAW);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return new Mesh(id, c.length / 8);
    }

    /** from the mixin: all tiles of the pass have been asked */
    public static void flush() {
        active = false;
        if (USED.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        RenderHelper.enableStandardItemLighting();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableTexture2D();
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        mc.getTextureMapBlocks().setBlurMipmap(false, false);
        if (stream == 0) stream = GL15.glGenBuffers();
        shader.bind();
        shader.set1i("Blocks", 0);
        shader.set1i("Light", 1);
        shader.set1i("FogMode", GL11.glIsEnabled(GL11.GL_FOG) ? GL11.glGetInteger(GL11.GL_FOG_MODE) : 0);
        for (int i = 0; i < FIRST + COUNT; i++) GL20.glEnableVertexAttribArray(i);
        for (int i = FIRST; i < FIRST + COUNT; i++) GL33.glVertexAttribDivisor(i, 1);
        for (Mesh m : USED) {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, m.buffer);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 32, 0);
            GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, 32, 12);
            GL20.glVertexAttribPointer(2, 3, GL11.GL_FLOAT, false, 32, 20);
            m.places.flip();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, stream);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, m.places, GL15.GL_STREAM_DRAW);
            for (int i = 0; i < 3; i++) GL20.glVertexAttribPointer(FIRST + i, 4, GL11.GL_FLOAT, false, STRIDE, i * 16);
            GL20.glVertexAttribPointer(FIRST + 3, 2, GL11.GL_FLOAT, false, STRIDE, 48);
            GL20.glVertexAttribPointer(FIRST + 4, 4, GL11.GL_UNSIGNED_BYTE, true, STRIDE, 56);
            GL20.glVertexAttribPointer(FIRST + 5, 2, GL11.GL_SHORT, false, STRIDE, 60);
            GL31.glDrawArraysInstanced(GL11.GL_QUADS, 0, m.corners, m.n);
            m.places.clear();
            m.n = 0;
        }
        USED.clear();
        for (int i = 0; i < FIRST + COUNT; i++) { if (i >= FIRST) GL33.glVertexAttribDivisor(i, 0); GL20.glDisableVertexAttribArray(i); }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        ShaderProgram.unbind();
        mc.getTextureMapBlocks().restoreLastBlurMipmap();
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
    }
}

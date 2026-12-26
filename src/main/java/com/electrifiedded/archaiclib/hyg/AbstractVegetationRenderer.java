package com.electrifiedded.archaiclib.hyg;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Instanced vegetation renderer. One instance = one block that grows vegetation; the template VBO
 * holds the geometry of every element (blade / tuft / plant / strand) of one block, ordered so that
 * drawing a prefix of it gives a uniformly thinned-out version. Far chunks draw a shorter prefix.
 *
 * All geometry is camera-relative: instance positions are chunk-local and the chunk origin is sent
 * as a per-draw uniform computed in double precision, so nothing jitters at large coordinates.
 */
public abstract class AbstractVegetationRenderer {

    private static final Pattern INCLUDE = Pattern.compile("^\\s*#include\\s+\"([^\"]+)\"\\s*$");
    private static final String SHADER_DIR = "assets/archaiclib/shaders/hyg/";

    /** Most instances one chunk may hold. */
    protected static final int MAX_INSTANCES = 4096;
    /** Rebuilding stops for this frame once it has taken this long, whatever the chunk budget says. */
    private static final long BUILD_NANOS = 2_000_000L;

    /** Shared scratch buffer for chunk rebuilds (render thread only). */
    private static ByteBuffer scratch = BufferUtils.createByteBuffer(MAX_INSTANCES * 64);

    protected int programId = -1;
    protected boolean isSupported = false;
    private boolean initFailed = false;
    protected int vboTemplate = -1;
    protected int elementCount = 1;
    private int vertsPerElement = 1;

    protected final Long2ObjectOpenHashMap<VegetationChunk> chunkCache = new Long2ObjectOpenHashMap<>(512);
    private final List<VegetationChunk> buildQueue = new ArrayList<>();
    private final List<VegetationChunk> visible = new ArrayList<>();
    /** Nearest first, but every waiting second counts as 60 blocks: far chunks cannot starve. */
    private static final Comparator<VegetationChunk> MOST_URGENT = (a, b) -> Float.compare(a.urgency, b.urgency);
    /** A distant chunk that keeps changing (light spreading) is rebuilt at most this often. */
    private static final long REBUILD_INTERVAL = 400_000_000L;
    /** -Dhyg.debug=true logs the state of every renderer once in two seconds. */
    private static final boolean DEBUG = Boolean.getBoolean("hyg.debug");
    private long debugAt;
    private static final Comparator<VegetationChunk> NEAREST = (a, b) -> Float.compare(a.nearDist, b.nearDist);

    // attribute locations
    protected int attribTemplate = -1;

    // common uniform locations
    private int uGameTime, uLightMap, uRenderDistance, uFogParams, uFogColor, uLightDir, uLightColor,
            uSkyColor, uWetness, uWindParams, uEyePos, uPlayerPos, uPixelScale, uLodParams,
            uElementCount, uChunkOffset, uChunkOrigin, uTrampleMap;

    // ─── hooks for subclasses ───
    public abstract boolean isEnabled();
    protected abstract String getShaderName();
    /** Draw mode of the template geometry (GL_TRIANGLES or GL_TRIANGLE_STRIP). */
    protected abstract int getDrawMode();
    /** Fill the template (4 floats per vertex), return vertices per element. */
    protected abstract int buildTemplate(List<float[]> out);
    protected abstract int getElementCount();
    /** Minimum density fraction at the far LOD end (0..1). */
    protected abstract float getMinDensity();
    /** Extra height above the instance's block for frustum culling. */
    protected abstract float getMaxPlantHeight();
    /** Distance below the instance's block covered by geometry (hanging vines). */
    protected float getMaxHangDepth() { return 0f; }
    protected abstract void resolveLocations();
    protected abstract void uploadCustomUniforms();
    protected abstract void bindInstanceAttribs();
    protected abstract void unbindInstanceAttribs();
    /** Scan the chunk and write instance data. Must update {@code target.minY/maxY}. Returns instance count. */
    protected abstract int buildChunk(World world, Chunk chunk, ByteBuffer out, VegetationChunk target);
    protected abstract int getBytesPerInstance();
    /** Extra GPU objects besides the template: called after the template is uploaded / on reload. */
    protected void createExtras() {}
    protected void deleteExtras() {}

    // ─── lifecycle ───

    public void reload() {
        deleteExtras();
        if (vboTemplate != -1) {
            OpenGlHelper.glDeleteBuffers(vboTemplate);
            vboTemplate = -1;
        }
        if (programId != -1) {
            OpenGlHelper.glDeleteProgram(programId);
            programId = -1;
        }
        isSupported = false;
        initFailed = false;
        clear();
    }

    public void clear() {
        for (VegetationChunk c : chunkCache.values()) c.dispose();
        chunkCache.clear();
        buildQueue.clear();
    }

    public void onChunkUnload(int cx, int cz) {
        VegetationChunk c = chunkCache.remove(ChunkPos.asLong(cx, cz));
        if (c != null) c.dispose();
    }

    public void markChunkDirty(int cx, int cz) {
        VegetationChunk c = chunkCache.get(ChunkPos.asLong(cx, cz));
        if (c != null) c.dirty = true;
    }

    private void init() {
        if (programId != -1 || initFailed) return;

        String name = getShaderName();
        int vert = createShader(SHADER_DIR + name + ".vert", GL20.GL_VERTEX_SHADER, "HYG_VERTEX");
        int frag = createShader(SHADER_DIR + name + ".frag", GL20.GL_FRAGMENT_SHADER, "HYG_FRAGMENT");
        if (vert == 0 || frag == 0) {
            if (vert != 0) OpenGlHelper.glDeleteShader(vert);
            if (frag != 0) OpenGlHelper.glDeleteShader(frag);
            initFailed = true;
            return;
        }

        programId = OpenGlHelper.glCreateProgram();
        OpenGlHelper.glAttachShader(programId, vert);
        OpenGlHelper.glAttachShader(programId, frag);
        // Location 0 must be a per-vertex attribute (some drivers alias it to gl_Vertex)
        GL20.glBindAttribLocation(programId, 0, "aTemplate");
        OpenGlHelper.glLinkProgram(programId);
        OpenGlHelper.glDeleteShader(vert);
        OpenGlHelper.glDeleteShader(frag);

        if (GL20.glGetProgrami(programId, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            HygLog.error("Shader link error (" + name + "): " + GL20.glGetProgramInfoLog(programId, 32768));
            OpenGlHelper.glDeleteProgram(programId);
            programId = -1;
            initFailed = true;
            return;
        }

        attribTemplate = GL20.glGetAttribLocation(programId, "aTemplate");
        uGameTime = loc("GameTime");
        uLightMap = loc("LightMap");
        uRenderDistance = loc("RenderDistance");
        uFogParams = loc("FogParams");
        uFogColor = loc("FogColor");
        uLightDir = loc("LightDir");
        uLightColor = loc("LightColor");
        uSkyColor = loc("SkyColor");
        uWetness = loc("Wetness");
        uWindParams = loc("WindParams");
        uEyePos = loc("EyePos");
        uPlayerPos = loc("PlayerPos");
        uPixelScale = loc("PixelScale");
        uLodParams = loc("LodParams");
        uElementCount = loc("ElementCount");
        uChunkOffset = loc("ChunkOffset");
        uChunkOrigin = loc("ChunkOrigin");
        uTrampleMap = loc("TrampleMap");
        resolveLocations();

        // Template VBO
        List<float[]> verts = new ArrayList<>();
        vertsPerElement = buildTemplate(verts);
        elementCount = getElementCount();
        FloatBuffer data = BufferUtils.createFloatBuffer(verts.size() * 4);
        for (float[] v : verts) data.put(v, 0, 4);
        data.flip();
        vboTemplate = OpenGlHelper.glGenBuffers();
        OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, vboTemplate);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);

        createExtras();
        isSupported = true;
    }

    protected final int loc(String uniform) {
        return GL20.glGetUniformLocation(programId, uniform);
    }

    protected final int attrib(String name) {
        return GL20.glGetAttribLocation(programId, name);
    }

    // ─── rendering ───

    /** Called by {@link VegetationPipeline} with GL state already prepared. */
    public void render(Frustum frustum) {
        init();
        if (!isSupported) return;

        Minecraft mc = Minecraft.getMinecraft();
        World world = mc.world;

        float renderDist = GrassConfig.grass.renderDistance;
        float lodEnd = renderDist * 0.9f;
        float lodStart = Math.min(Math.max(6f, renderDist * 0.12f * GrassConfig.grass.lodBias), lodEnd * 0.95f);
        float minDensity = getMinDensity();

        double eyeWX = FrameEnv.camX + FrameEnv.eyeX;
        double eyeWY = FrameEnv.camY + FrameEnv.eyeY;
        double eyeWZ = FrameEnv.camZ + FrameEnv.eyeZ;
        int pX = (int) Math.floor(eyeWX) >> 4;
        int pZ = (int) Math.floor(eyeWZ) >> 4;
        int radius = (int) Math.ceil(renderDist / 16.0f);
        int disposal = radius + 3;

        Iterator<VegetationChunk> it = chunkCache.values().iterator();
        while (it.hasNext()) {
            VegetationChunk c = it.next();
            if (Math.abs(c.chunkX - pX) > disposal || Math.abs(c.chunkZ - pZ) > disposal) {
                c.dispose();
                it.remove();
            }
        }

        // ── pass 1: visibility + build queue ──
        visible.clear();
        buildQueue.clear();
        long now = System.nanoTime();
        float hang = getMaxHangDepth();
        float plantH = getMaxPlantHeight();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                int cx = pX + x, cz = pZ + z;
                double minX = cx << 4, minZ = cz << 4;
                double hdx = Math.max(0, Math.max(minX - eyeWX, eyeWX - (minX + 16)));
                double hdz = Math.max(0, Math.max(minZ - eyeWZ, eyeWZ - (minZ + 16)));
                if (hdx * hdx + hdz * hdz > renderDist * renderDist) continue;

                long key = ChunkPos.asLong(cx, cz);
                VegetationChunk c = chunkCache.get(key);
                if (c == null) {
                    if (world.getChunkProvider().getLoadedChunk(cx, cz) == null) continue;
                    c = new VegetationChunk(cx, cz);
                    chunkCache.put(key, c);
                }

                // The bounds of a changed chunk are out of date (an empty one has none): judge it by the whole
                // column, otherwise it would look too far away and never be rebuilt.
                boolean bounds = c.built && !c.dirty;
                if (bounds && c.instanceCount == 0) continue;
                double minY = bounds ? c.minY - hang : 0;
                double maxY = bounds ? c.maxY + plantH : world.getHeight();
                double vdy = Math.max(0, Math.max(minY - eyeWY, eyeWY - maxY));
                c.nearDist = (float) Math.sqrt(hdx * hdx + hdz * hdz + vdy * vdy);
                if (c.nearDist > renderDist) continue;

                if ((!c.built || c.dirty) && isReadyToBuild(world, cx, cz)) {
                    if (c.waitingSince == 0) c.waitingSince = now;
                    if (!c.built || c.nearDist < 24f || now - c.builtAt > REBUILD_INTERVAL) {
                        c.urgency = c.nearDist - (now - c.waitingSince) * 60e-9f;
                        buildQueue.add(c);
                    }
                }
                if (frustum != null && !frustum.isBoxInFrustum(
                        minX, minY, minZ, minX + 16, maxY, minZ + 16)) {
                    c.occluded = false; // unknown once it comes back into view
                    continue;
                }
                visible.add(c);
            }
        }

        // ── pass 2: rebuild the nearest chunks within the frame budget ──
        if (!buildQueue.isEmpty()) {
            buildQueue.sort(MOST_URGENT);
            long started = System.nanoTime();
            int budget = GrassConfig.performance.chunkBuildsPerFrame;
            for (int i = 0; i < buildQueue.size() && i < budget; i++) {
                rebuild(world, buildQueue.get(i));
                if (System.nanoTime() - started > BUILD_NANOS) break;
            }
        }

        if (DEBUG && now - debugAt > 2_000_000_000L) {
            debugAt = now;
            int hidden = 0, blocks = 0;
            float oldest = 0f;
            for (VegetationChunk c : visible) {
                if (c.occluded) hidden++;
                blocks += c.instanceCount;
            }
            for (VegetationChunk c : buildQueue) if (c.waitingSince != 0) oldest = Math.max(oldest, (now - c.waitingSince) * 1e-9f);
            HygLog.info(getShaderName() + ": visible " + visible.size() + " hidden " + hidden + " blocks " + blocks
                    + " queue " + buildQueue.size() + " longest wait " + oldest + " s");
        }

        // ── pass 3: draw, nearest first so the depth test rejects what is hidden ──
        if (visible.isEmpty()) return;
        visible.sort(NEAREST);
        OpenGlHelper.glUseProgram(programId);
        uploadCommonUniforms(renderDist, lodStart, lodEnd, minDensity);
        uploadCustomUniforms();

        OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, vboTemplate);
        GL20.glEnableVertexAttribArray(attribTemplate);
        GL20.glVertexAttribPointer(attribTemplate, 4, GL11.GL_FLOAT, false, 16, 0);
        ARBInstancedArrays.glVertexAttribDivisorARB(attribTemplate, 0);

        drawChunks(visible, frustum, renderDist, lodStart, lodEnd, minDensity);

        unbindInstanceAttribs();
        GL20.glDisableVertexAttribArray(attribTemplate);
        OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);
        OpenGlHelper.glUseProgram(0);
        afterDraw(visible);
        visible.clear();
    }

    /** Runs after the program is unbound (occlusion proxies). */
    protected void afterDraw(List<VegetationChunk> chunks) {}

    /** Draws every chunk of the list; program, uniforms and the template are already bound. */
    protected void drawChunks(List<VegetationChunk> chunks, Frustum frustum, float renderDist,
                              float lodStart, float lodEnd, float minDensity) {
        int mode = getDrawMode();
        for (VegetationChunk c : chunks) {
            if (!c.built || c.instanceCount == 0) continue;

            // LOD prefix: only elements that can survive at the chunk's nearest point
            float keep = lodKeep(c.nearDist, lodStart, lodEnd, minDensity) * 1.12f;
            int elements = Math.min(elementCount, (int) Math.ceil(keep * elementCount) + 1);
            if (elements <= 0) continue;

            uploadChunkUniforms(c);
            OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, c.vboId);
            bindInstanceAttribs();
            GL31.glDrawArraysInstanced(mode, 0, elements * vertsPerElement, c.instanceCount);
        }
    }

    protected final void uploadChunkUniforms(VegetationChunk c) {
        if (uChunkOffset >= 0) GL20.glUniform3f(uChunkOffset,
                (float) ((c.chunkX << 4) - FrameEnv.camX),
                (float) (-FrameEnv.camY),
                (float) ((c.chunkZ << 4) - FrameEnv.camZ));
        if (uChunkOrigin >= 0) GL20.glUniform2f(uChunkOrigin,
                FrameEnv.wrap(c.chunkX << 4), FrameEnv.wrap(c.chunkZ << 4));
    }

    private static boolean isReadyToBuild(World world, int cx, int cz) {
        // Wait for neighbours so smooth lighting / edge checks at chunk borders are correct
        return world.getChunkProvider().getLoadedChunk(cx, cz) != null
                && world.getChunkProvider().getLoadedChunk(cx + 1, cz) != null
                && world.getChunkProvider().getLoadedChunk(cx - 1, cz) != null
                && world.getChunkProvider().getLoadedChunk(cx, cz + 1) != null
                && world.getChunkProvider().getLoadedChunk(cx, cz - 1) != null;
    }

    private void rebuild(World world, VegetationChunk c) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(c.chunkX, c.chunkZ);
        c.dirty = false;
        c.built = true;
        c.waitingSince = 0;
        c.builtAt = System.nanoTime();
        if (chunk == null) {
            c.instanceCount = 0;
            return;
        }
        int stride = getBytesPerInstance();
        if (scratch.capacity() < MAX_INSTANCES * stride) scratch = BufferUtils.createByteBuffer(MAX_INSTANCES * stride);
        scratch.clear();
        c.minY = Integer.MAX_VALUE;
        c.maxY = 0;
        int count = buildChunk(world, chunk, scratch, c);
        scratch.position(0).limit(count * stride);
        c.upload(scratch, count);
    }

    private void uploadCommonUniforms(float renderDist, float lodStart, float lodEnd, float minDensity) {
        if (uGameTime >= 0) GL20.glUniform1f(uGameTime, FrameEnv.time);
        if (uLightMap >= 0) GL20.glUniform1i(uLightMap, 1);
        if (uTrampleMap >= 0) GL20.glUniform1i(uTrampleMap, 2);
        if (uRenderDistance >= 0) GL20.glUniform1f(uRenderDistance, renderDist);
        if (uFogParams >= 0) GL20.glUniform4f(uFogParams, FrameEnv.fogStart, FrameEnv.fogEnd, FrameEnv.fogDensity, FrameEnv.fogMode);
        if (uFogColor >= 0) GL20.glUniform3f(uFogColor, FrameEnv.fogR, FrameEnv.fogG, FrameEnv.fogB);
        if (uLightDir >= 0) GL20.glUniform3f(uLightDir, FrameEnv.lightDirX, FrameEnv.lightDirY, FrameEnv.lightDirZ);
        if (uLightColor >= 0) GL20.glUniform3f(uLightColor, FrameEnv.lightR, FrameEnv.lightG, FrameEnv.lightB);
        if (uSkyColor >= 0) GL20.glUniform3f(uSkyColor, FrameEnv.skyR, FrameEnv.skyG, FrameEnv.skyB);
        if (uWetness >= 0) GL20.glUniform1f(uWetness, FrameEnv.wetness);
        if (uWindParams >= 0) GL20.glUniform4f(uWindParams, FrameEnv.windDirX, FrameEnv.windDirZ, FrameEnv.windStrength, FrameEnv.gustSpeed);
        if (uEyePos >= 0) GL20.glUniform3f(uEyePos, FrameEnv.eyeX, FrameEnv.eyeY, FrameEnv.eyeZ);
        if (uPlayerPos >= 0) GL20.glUniform3f(uPlayerPos, FrameEnv.playerX, FrameEnv.playerY, FrameEnv.playerZ);
        if (uPixelScale >= 0) GL20.glUniform1f(uPixelScale, FrameEnv.pixelScale);
        if (uLodParams >= 0) GL20.glUniform3f(uLodParams, lodStart, lodEnd, minDensity);
        if (uElementCount >= 0) GL20.glUniform1f(uElementCount, elementCount);
    }

    /** Must match lodKeep() in common.glsl. */
    private static float lodKeep(float d, float start, float end, float minDensity) {
        return FrameEnv.lerp(1f, minDensity, FrameEnv.smoothstep(start, end, d));
    }

    // ─── helpers for subclasses ───

    protected static void instanceAttrib(int loc, int size, int strideFloats, int offsetFloats) {
        if (loc < 0) return;
        GL20.glEnableVertexAttribArray(loc);
        GL20.glVertexAttribPointer(loc, size, GL11.GL_FLOAT, false, strideFloats * 4, offsetFloats * 4L);
        ARBInstancedArrays.glVertexAttribDivisorARB(loc, 1);
    }

    protected static void disableInstanceAttribs(int... locs) {
        for (int loc : locs) {
            if (loc < 0) continue;
            ARBInstancedArrays.glVertexAttribDivisorARB(loc, 0);
            GL20.glDisableVertexAttribArray(loc);
        }
    }

    private static int createShader(String path, int type, String stageDefine) {
        String code = loadSource(path, stageDefine, 0);
        if (code == null) return 0;
        int shader = OpenGlHelper.glCreateShader(type);
        byte[] bytes = code.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = BufferUtils.createByteBuffer(bytes.length);
        buffer.put(bytes).flip();
        OpenGlHelper.glShaderSource(shader, buffer);
        OpenGlHelper.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            HygLog.error("Shader compile error (" + path + "):\n" + OpenGlHelper.glGetShaderInfoLog(shader, 32768));
            OpenGlHelper.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    /** Loads a shader, resolving {@code #include "file"} and injecting the stage define after #version. */
    private static String loadSource(String path, String stageDefine, int depth) {
        if (depth > 4) return null;
        try (InputStream is = AbstractVegetationRenderer.class.getClassLoader().getResourceAsStream(path)) {
            if (is == null) {
                HygLog.error("Shader not found: " + path);
                return null;
            }
            StringBuilder sb = new StringBuilder();
            BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher m = INCLUDE.matcher(line);
                if (m.matches()) {
                    String inc = loadSource(SHADER_DIR + m.group(1), null, depth + 1);
                    if (inc == null) return null;
                    sb.append(inc).append('\n');
                    continue;
                }
                sb.append(line).append('\n');
                if (stageDefine != null && line.startsWith("#version")) {
                    sb.append("#define ").append(stageDefine).append('\n');
                }
            }
            return sb.toString();
        } catch (Exception e) {
            HygLog.error("Failed to read shader " + path + ": " + e);
            return null;
        }
    }

    // ─── per-chunk GPU data ───
    public static final class VegetationChunk {
        public final int chunkX, chunkZ;
        int vboId = -1;
        int instanceCount = 0;
        boolean dirty = false;
        boolean built = false;
        public int minY = 0, maxY = 4096;
        float nearDist;
        /** nanoTime since when it waits for a rebuild (0 = it does not) and of the last rebuild. */
        long waitingSince, builtAt;
        float urgency;
        /** Renderer specific: instance ranges of sub-cells, null when unused. */
        short[] cells;
        // occlusion query state, see GrassRenderer
        int query = 0;
        boolean queryPending = false;
        boolean occluded = false;

        VegetationChunk(int x, int z) {
            this.chunkX = x;
            this.chunkZ = z;
        }

        public void includeY(int y) {
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
        }

        void upload(ByteBuffer data, int count) {
            instanceCount = count;
            if (count == 0) {
                if (vboId != -1) {
                    OpenGlHelper.glDeleteBuffers(vboId);
                    vboId = -1;
                }
                return;
            }
            if (vboId == -1) vboId = OpenGlHelper.glGenBuffers();
            OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, vboId);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
            OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, 0);
        }

        void dispose() {
            if (vboId != -1) {
                OpenGlHelper.glDeleteBuffers(vboId);
                vboId = -1;
            }
            if (query != 0) {
                GL15.glDeleteQueries(query);
                query = 0;
            }
            queryPending = false;
            occluded = false;
            instanceCount = 0;
            built = false;
            dirty = false;
        }
    }
}

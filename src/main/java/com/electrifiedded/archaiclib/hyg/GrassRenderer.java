package com.electrifiedded.archaiclib.hyg;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.IResource;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeColorHelper;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GLContext;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Grass on top of grass blocks. Two styles:
 *  - realistic: hundreds of thin blades per block growing in tufts, over a soil quad. Indexed triangles with
 *    five geometry LODs; instances are in Morton order, so any 8x8 / 4x4 cell of a chunk is one contiguous
 *    range with its own LOD. Chunks hidden behind terrain are skipped with occlusion queries.
 *  - pixel: crossed tufts textured with a procedurally drawn 16px-per-block atlas
 */
public class GrassRenderer extends AbstractVegetationRenderer {

    /** x y z (shorts + pad), colour (3 bytes + pad), block light (4 bytes), sky light (4 bytes). */
    private static final int STRIDE = 20;

    /** Heights of the vertex pairs along a blade per geometry LOD; the tip is one more vertex. */
    private static final float[][] LOD_ROWS = {
            {0f, .14f, .28f, .42f, .56f, .70f, .84f}, {0f, .25f, .5f, .75f}, {0f, .36f, .72f}, {0f, .55f}, {0f}
    };
    /** A LOD is used up to this distance (scaled by lodBias). */
    private static final float[] LOD_DIST = {1.5f, 5f, 12f, 26f};
    private static final float FULL_DENSITY_DIST = 4.5f;
    private static final float THIN_DIST = 24f;
    private static final float MIN_DENSITY = 0.02f;
    private static final float BLADE_FADE = 0.18f;
    /** A cell is split while it is nearer than its size times this. */
    private static final float SPLIT = 3f;
    /** Chunks nearer than this are always drawn. */
    private static final float QUERY_MIN_DIST = 12f;

    private int indexBuffer = -1;
    private final int[] lodStart = new int[LOD_ROWS.length];
    private final int[] lodIndices = new int[LOD_ROWS.length];
    private boolean baseInstance;
    private float[] groundTint;
    private final short[] columnCount = new short[256];
    private final int[] found = new int[MAX_INSTANCES];

    private int aLocalPos, aColor, aLightBlock, aLightSky;
    private int uBaseHeight, uHeightVariation, uNoiseScale, uBladeCurvature, uBladeWidth, uColorVariation,
            uEnableAO, uInteraction, uSpecular, uTranslucency, uGrassAtlas, uBrightness,
            uNoiseMap, uNoiseFreq, uTrampleOn, uGroundTint, uLodParams;

    private Set<Block> grassBlocks = Collections.emptySet();

    private boolean pixel() { return GrassConfig.grass.renderStyle == 1; }

    @Override public boolean isEnabled() { return true; }
    @Override protected String getShaderName() { return pixel() ? "grass_pixel" : "grass_realistic"; }
    @Override protected int getDrawMode() { return GL11.GL_TRIANGLE_STRIP; }
    @Override protected int getBytesPerInstance() { return STRIDE; }
    @Override protected float getMinDensity() { return pixel() ? 0.35f : MIN_DENSITY; }
    @Override protected float getMaxPlantHeight() {
        return GrassConfig.grass.baseHeight + GrassConfig.grass.heightVariation + 0.3f;
    }
    @Override protected int getElementCount() {
        return pixel() ? GrassConfig.grass.pixelTuftsPerBlock : GrassConfig.grass.bladesPerBlock;
    }

    @Override
    protected int buildTemplate(List<float[]> out) {
        int n = getElementCount();
        if (pixel()) {
            // Per tuft: two crossed quads, each 3 rows x 2 columns as a strip, joined by degenerate vertices
            for (int i = 0; i < n; i++) {
                for (int q = 0; q < 2; q++) {
                    out.add(new float[]{i, 0f, -1f, q});          // degenerate (repeat first)
                    for (int r = 0; r < 3; r++) {
                        float row = r * 0.5f;
                        out.add(new float[]{i, row, -1f, q});
                        out.add(new float[]{i, row, 1f, q});
                    }
                    out.add(new float[]{i, 1f, 1f, q});           // degenerate (repeat last)
                }
            }
            return 16;
        }
        // Ground quad, then the blades of every LOD one after another
        out.add(new float[]{0f, 0f, -1f, 1f});
        out.add(new float[]{0f, 0f, 1f, 1f});
        out.add(new float[]{0f, 1f, -1f, 1f});
        out.add(new float[]{0f, 1f, 1f, 1f});
        for (float[] rows : LOD_ROWS) {
            for (int i = 0; i < n; i++) {
                for (float t : rows) {
                    out.add(new float[]{i, t, -1f, 0f});
                    out.add(new float[]{i, t, 1f, 0f});
                }
                out.add(new float[]{i, 1f, 0f, 0f});
            }
        }
        return 1;
    }

    @Override
    protected void createExtras() {
        if (pixel()) return;
        baseInstance = GLContext.getCapabilities().OpenGL42;
        int n = getElementCount(), total = 0;
        for (float[] rows : LOD_ROWS) total += 6 + n * ((rows.length - 1) * 6 + 3);
        // up to 600 blades * 37 vertices + 4 stays below 65536
        ShortBuffer idx = BufferUtils.createShortBuffer(total);
        int base = 4;
        for (int l = 0; l < LOD_ROWS.length; l++) {
            int rows = LOD_ROWS[l].length;
            lodStart[l] = idx.position();
            lodIndices[l] = (rows - 1) * 6 + 3;
            tri(idx, 0, 1, 2);
            tri(idx, 2, 1, 3);
            for (int i = 0; i < n; i++) {
                for (int r = 0; r < rows - 1; r++) {
                    int a = base + r * 2;
                    tri(idx, a, a + 1, a + 2);
                    tri(idx, a + 2, a + 1, a + 3);
                }
                int a = base + (rows - 1) * 2;
                tri(idx, a, a + 1, a + 2);
                base += rows * 2 + 1;
            }
        }
        idx.flip();
        indexBuffer = OpenGlHelper.glGenBuffers();
        OpenGlHelper.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, idx, GL15.GL_STATIC_DRAW);
        OpenGlHelper.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
        groundTint = meanOfGrassTop();
    }

    private static void tri(ShortBuffer out, int a, int b, int c) {
        out.put((short) a).put((short) b).put((short) c);
    }

    @Override
    protected void deleteExtras() {
        if (indexBuffer != -1) {
            OpenGlHelper.glDeleteBuffers(indexBuffer);
            indexBuffer = -1;
        }
    }

    /** Mean colour of the grass block's top texture (resource packs included): far grass fades into it. */
    private static float[] meanOfGrassTop() {
        try (IResource res = Minecraft.getMinecraft().getResourceManager()
                .getResource(new ResourceLocation("textures/blocks/grass_top.png"))) {
            BufferedImage img = TextureUtil.readBufferedImage(res.getInputStream());
            int w = img.getWidth(), h = Math.min(img.getHeight(), w);
            long r = 0, g = 0, b = 0;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int p = img.getRGB(x, y);
                    r += p >> 16 & 255;
                    g += p >> 8 & 255;
                    b += p & 255;
                }
            float k = 1f / (255f * w * h);
            return new float[]{r * k, g * k, b * k};
        } catch (Exception e) {
            return new float[]{0.58f, 0.58f, 0.58f};
        }
    }

    // ─── drawing ───

    /** Must match bladeKeep() in common.glsl. */
    private static float bladeKeep(float d, float full) {
        d = Math.max(d, 0.01f);
        return Math.max(MIN_DENSITY, Math.min(1f, full / d * Math.max(0.4f, Math.min(1f, THIN_DIST / d))));
    }

    @Override
    protected void drawChunks(List<VegetationChunk> chunks, Frustum frustum, float renderDist,
                              float start, float end, float minDensity) {
        if (pixel()) {
            super.drawChunks(chunks, frustum, renderDist, start, end, minDensity);
            return;
        }
        float bias = GrassConfig.grass.lodBias;
        float full = FULL_DENSITY_DIST * bias;
        if (uLodParams >= 0) GL20.glUniform3f(uLodParams, full, THIN_DIST, MIN_DENSITY);
        boolean cull = GrassConfig.performance.occlusionCulling;

        OpenGlHelper.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
        for (VegetationChunk c : chunks) {
            if (!c.built || c.instanceCount == 0) continue;
            readQuery(c);
            if (cull && c.occluded && c.nearDist > QUERY_MIN_DIST) continue;
            uploadChunkUniforms(c);
            OpenGlHelper.glBindBuffer(OpenGlHelper.GL_ARRAY_BUFFER, c.vboId);
            bindInstanceAttribs();
            drawCell(c, frustum, 0, 0, 16, 0, renderDist, full, bias);
        }
        OpenGlHelper.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
    }

    /** One square cell of a chunk; {@code cell} = index of its first 4x4 cell in Morton order. */
    private void drawCell(VegetationChunk c, Frustum frustum, int ox, int oz, int size, int cell,
                          float renderDist, float full, float bias) {
        int cells = size * size >> 4;
        int first = c.cells[cell], count = c.cells[cell + cells] - first;
        if (count == 0) return;

        double x0 = (c.chunkX << 4) + ox, z0 = (c.chunkZ << 4) + oz;
        double y0 = c.minY, y1 = c.maxY + getMaxPlantHeight();
        double ex = FrameEnv.camX + FrameEnv.eyeX, ey = FrameEnv.camY + FrameEnv.eyeY, ez = FrameEnv.camZ + FrameEnv.eyeZ;
        double dx = Math.max(0, Math.max(x0 - ex, ex - x0 - size));
        // blades start at the block tops, which lie between minY and maxY
        double dy = Math.max(0, Math.max(y0 - ey, ey - c.maxY));
        double dz = Math.max(0, Math.max(z0 - ez, ez - z0 - size));
        float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist > renderDist) return;
        // blades of the edge blocks lean over the cell border
        if (size < 16 && frustum != null
                && !frustum.isBoxInFrustum(x0 - 1, y0, z0 - 1, x0 + size + 1, y1, z0 + size + 1)) return;

        if (size > 4 && dist < size * SPLIT) {
            int h = size >> 1, q = cells >> 2;
            // nearest quarter first
            int near = (ex > x0 + h ? 1 : 0) | (ez > z0 + h ? 2 : 0);
            for (int i = 0; i < 4; i++) {
                int k = near ^ i;
                drawCell(c, frustum, ox + h * (k & 1), oz + h * (k >> 1), h, cell + q * k, renderDist, full, bias);
            }
            return;
        }

        int lod = 0;
        while (lod < LOD_DIST.length && dist > LOD_DIST[lod] * bias) lod++;
        int blades = Math.min(elementCount, (int) Math.ceil(bladeKeep(dist, full) * (1f + BLADE_FADE) * elementCount));
        boolean ground = GrassConfig.grass.groundCover;
        int indices = blades * lodIndices[lod] + (ground ? 6 : 0);
        long offset = (lodStart[lod] + (ground ? 0 : 6)) * 2L;
        if (baseInstance) {
            GL42.glDrawElementsInstancedBaseInstance(GL11.GL_TRIANGLES, indices, GL11.GL_UNSIGNED_SHORT, offset, count, first);
        } else {
            pointInstanceAttribs(first);
            GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, indices, GL11.GL_UNSIGNED_SHORT, offset, count);
        }
    }

    // ─── occlusion ───

    private static void readQuery(VegetationChunk c) {
        if (!c.queryPending || GL15.glGetQueryObjecti(c.query, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return;
        c.occluded = GL15.glGetQueryObjecti(c.query, GL15.GL_QUERY_RESULT) == 0;
        c.queryPending = false;
    }

    /**
     * Tests a box around every distant chunk against the finished opaque depth; the answer is read some frames
     * later without waiting. The box is a block larger than the grass, so it is seen before the grass is.
     */
    @Override
    protected void afterDraw(List<VegetationChunk> chunks) {
        if (pixel() || !GrassConfig.performance.occlusionCulling) return;
        boolean any = false;
        float ex = FrameEnv.eyeX, ey = FrameEnv.eyeY, ez = FrameEnv.eyeZ;
        for (VegetationChunk c : chunks) {
            if (!c.built || c.instanceCount == 0 || c.queryPending) continue;
            if (c.nearDist <= QUERY_MIN_DIST) {
                c.occluded = false;
                continue;
            }
            if (!any) {
                any = true;
                GlStateManager.colorMask(false, false, false, false);
                GlStateManager.depthMask(false);
                GlStateManager.disableTexture2D();
                GlStateManager.disableAlpha();
            }
            if (c.query == 0) c.query = GL15.glGenQueries();
            float x0 = (float) ((c.chunkX << 4) - FrameEnv.camX) - 1f, z0 = (float) ((c.chunkZ << 4) - FrameEnv.camZ) - 1f;
            float y0 = (float) (c.minY - FrameEnv.camY) - 0.5f, y1 = (float) (c.maxY - FrameEnv.camY) + getMaxPlantHeight() + 1f;
            GL15.glBeginQuery(GL15.GL_SAMPLES_PASSED, c.query);
            box(x0, y0, z0, x0 + 18f, y1, z0 + 18f, ex, ey, ez);
            GL15.glEndQuery(GL15.GL_SAMPLES_PASSED);
            c.queryPending = true;
        }
        if (any) {
            GlStateManager.enableAlpha();
            GlStateManager.enableTexture2D();
            GlStateManager.depthMask(true);
            GlStateManager.colorMask(true, true, true, true);
        }
    }

    private static void box(float x0, float y0, float z0, float x1, float y1, float z1, float ex, float ey, float ez) {
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
        // only the faces turned to the eye
        if (ey > y1 || ey < y0) {
            float y = ey > y1 ? y1 : y0;
            b.pos(x0, y, z0).endVertex(); b.pos(x1, y, z0).endVertex(); b.pos(x1, y, z1).endVertex(); b.pos(x0, y, z1).endVertex();
        }
        if (ex > x1 || ex < x0) {
            float x = ex > x1 ? x1 : x0;
            b.pos(x, y0, z0).endVertex(); b.pos(x, y1, z0).endVertex(); b.pos(x, y1, z1).endVertex(); b.pos(x, y0, z1).endVertex();
        }
        if (ez > z1 || ez < z0) {
            float z = ez > z1 ? z1 : z0;
            b.pos(x0, y0, z).endVertex(); b.pos(x1, y0, z).endVertex(); b.pos(x1, y1, z).endVertex(); b.pos(x0, y1, z).endVertex();
        }
        Tessellator.getInstance().draw();
    }

    @Override
    protected void resolveLocations() {
        aLocalPos = attrib("aLocalPos");
        aColor = attrib("aColor");
        aLightBlock = attrib("aLightBlock");
        aLightSky = attrib("aLightSky");

        uBaseHeight = loc("BaseHeight");
        uHeightVariation = loc("HeightVariation");
        uNoiseScale = loc("NoiseScale");
        uBladeCurvature = loc("BladeCurvature");
        uBladeWidth = loc("BladeWidth");
        uColorVariation = loc("ColorVariation");
        uEnableAO = loc("EnableAO");
        uInteraction = loc("Interaction");
        uSpecular = loc("SpecularStrength");
        uTranslucency = loc("Translucency");
        uGrassAtlas = loc("GrassAtlas");
        uBrightness = loc("Brightness");
        uNoiseMap = loc("NoiseMap");
        uNoiseFreq = loc("NoiseFreq");
        uTrampleOn = loc("TrampleOn");
        uGroundTint = loc("GroundTint");
        uLodParams = loc("LodParams");

        Set<Block> set = Collections.newSetFromMap(new IdentityHashMap<>());
        for (String name : GrassConfig.grass.grassBlocks) {
            Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(name.trim()));
            if (b != null && b != net.minecraft.init.Blocks.AIR) set.add(b);
        }
        grassBlocks = set;
    }

    @Override
    protected void uploadCustomUniforms() {
        GrassConfig.GrassSettings g = GrassConfig.grass;
        if (uBaseHeight >= 0) GL20.glUniform1f(uBaseHeight, g.baseHeight);
        if (uHeightVariation >= 0) GL20.glUniform1f(uHeightVariation, g.heightVariation);
        if (uNoiseScale >= 0) GL20.glUniform1f(uNoiseScale, g.noiseScale);
        if (uBladeCurvature >= 0) GL20.glUniform1f(uBladeCurvature, g.bladeCurvature);
        if (uBladeWidth >= 0) GL20.glUniform1f(uBladeWidth, g.bladeWidth);
        if (uColorVariation >= 0) GL20.glUniform1f(uColorVariation, g.colorVariation);
        if (uEnableAO >= 0) GL20.glUniform1f(uEnableAO, g.enableAO ? 1f : 0f);
        if (uInteraction >= 0) GL20.glUniform1f(uInteraction, g.playerInteraction ? 1f : 0f);
        if (uSpecular >= 0) GL20.glUniform1f(uSpecular, g.specularStrength);
        if (uTranslucency >= 0) GL20.glUniform1f(uTranslucency, g.translucency);
        if (uGrassAtlas >= 0) GL20.glUniform1i(uGrassAtlas, 3);
        if (uBrightness >= 0) GL20.glUniform1f(uBrightness, g.brightness);
        if (uNoiseMap >= 0) GL20.glUniform1i(uNoiseMap, 3);
        if (uNoiseFreq >= 0) {
            // a power of two keeps the noise seamless where wrapped world coordinates start over;
            // the largest hills of the texture are a quarter of the tile wide
            int tile = Math.max(8, Math.min(1024, Integer.highestOneBit(Math.round(g.noiseScale * 5.6f))));
            GL20.glUniform1f(uNoiseFreq, 1f / tile);
        }
        if (uTrampleOn >= 0) GL20.glUniform1f(uTrampleOn, TrampleMap.hasTrampled() ? 1f : 0f);
        if (uGroundTint >= 0 && groundTint != null) GL20.glUniform3f(uGroundTint, groundTint[0], groundTint[1], groundTint[2]);
    }

    @Override
    protected void bindInstanceAttribs() {
        for (int loc : new int[]{aLocalPos, aColor, aLightBlock, aLightSky}) {
            if (loc < 0) continue;
            GL20.glEnableVertexAttribArray(loc);
            ARBInstancedArrays.glVertexAttribDivisorARB(loc, 1);
        }
        pointInstanceAttribs(0);
    }

    private void pointInstanceAttribs(int first) {
        long o = (long) first * STRIDE;
        if (aLocalPos >= 0) GL20.glVertexAttribPointer(aLocalPos, 3, GL11.GL_SHORT, false, STRIDE, o);
        if (aColor >= 0) GL20.glVertexAttribPointer(aColor, 3, GL11.GL_UNSIGNED_BYTE, true, STRIDE, o + 8);
        if (aLightBlock >= 0) GL20.glVertexAttribPointer(aLightBlock, 4, GL11.GL_UNSIGNED_BYTE, false, STRIDE, o + 12);
        if (aLightSky >= 0) GL20.glVertexAttribPointer(aLightSky, 4, GL11.GL_UNSIGNED_BYTE, false, STRIDE, o + 16);
    }

    @Override
    protected void unbindInstanceAttribs() {
        disableInstanceAttribs(aLocalPos, aColor, aLightBlock, aLightSky);
    }

    @Override
    protected int buildChunk(World world, Chunk chunk, ByteBuffer out, VegetationChunk target) {
        if (grassBlocks.isEmpty()) return 0;

        // find the blocks first, then write them column by column in Morton order
        Arrays.fill(columnCount, (short) 0);
        int count = 0;
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        int top = world.getHeight() - 1;
        scan:
        for (int s = 0; s < sections.length; s++) {
            ExtendedBlockStorage sec = sections[s];
            if (sec == Chunk.NULL_BLOCK_STORAGE || sec.isEmpty()) continue;
            for (int ly = 0; ly < 16; ly++) {
                int y = (s << 4) + ly;
                if (y >= top) break;
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        if (!grassBlocks.contains(sec.get(lx, ly, lz).getBlock())) continue;
                        if (!canGrowAbove(chunk.getBlockState(lx, y + 1, lz))) continue;
                        if (count >= MAX_INSTANCES) break scan;
                        int m = morton(lx, lz);
                        columnCount[m]++;
                        found[count++] = m << 16 | y;
                    }
                }
            }
        }
        if (target.cells == null) target.cells = new short[17];
        for (int i = 0, sum = 0; i <= 256; i++) {
            if ((i & 15) == 0) target.cells[i >> 4] = (short) sum;
            if (i < 256) sum += columnCount[i];
        }
        if (count == 0) return 0;
        Arrays.sort(found, 0, count);

        int baseX = chunk.x << 4, baseZ = chunk.z << 4;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LightSampler light = new LightSampler(world);
        for (int i = 0; i < count; i++) {
            int m = found[i] >> 16, y = found[i] & 0xFFFF;
            int lx = unmorton(m), lz = unmorton(m >> 1);
            pos.setPos(baseX + lx, y, baseZ + lz);
            int color = BiomeColorHelper.getGrassColorAtPos(world, pos);
            out.putShort((short) lx).putShort((short) (y + 1)).putShort((short) lz).putShort((short) 0);
            out.put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) 0);
            light.sampleCorners(baseX + lx, y + 1, baseZ + lz, out);
            target.includeY(y + 1);
        }
        return count;
    }

    private static int morton(int x, int z) {
        int m = 0;
        for (int i = 0; i < 4; i++) m |= (x >> i & 1) << 2 * i | (z >> i & 1) << 2 * i + 1;
        return m;
    }

    private static int unmorton(int m) {
        return m & 1 | m >> 1 & 2 | m >> 2 & 4 | m >> 3 & 8;
    }

    /** Grass only grows into air / plants — never into liquids, snow, carpets or solid blocks. */
    public static boolean canGrowAbove(IBlockState above) {
        Material m = above.getMaterial();
        if (m == Material.AIR) return true;
        if (m.isLiquid() || m == Material.SNOW || m == Material.CRAFTED_SNOW || m == Material.CARPET) return false;
        return !above.isOpaqueCube() && !m.blocksMovement();
    }
}

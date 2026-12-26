package com.electrifiedded.archaiclib.hyg;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeColorHelper;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.BiomeDictionary;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.List;

/** Cattails standing in shallow water of swamps and rivers. */
public class CattailRenderer extends AbstractVegetationRenderer {

    private static final int FLOATS = 8; // pos(3) color(3) light(2)
    private static final int LEAVES = 4;
    private static final int STEM_SIDES = 4, HEAD_SIDES = 6, SPIKE_SIDES = 3, LEAF_SEGMENTS = 5;
    private static final float[] HEAD_RINGS = {0f, 0.12f, 0.5f, 0.88f, 1f};

    private int aLocalPos, aColor, aLight;
    private int uBaseHeight, uHeadSize, uSwayStrength, uInteraction;

    @Override public boolean isEnabled() { return GrassConfig.cattail.enableCattails; }
    @Override protected String getShaderName() { return "cattail"; }
    @Override protected int getDrawMode() { return GL11.GL_TRIANGLES; }
    @Override protected int getBytesPerInstance() { return FLOATS * 4; }
    @Override protected float getMinDensity() { return 0.4f; }
    @Override protected float getMaxPlantHeight() { return (GrassConfig.cattail.baseHeight + 0.9f) * 1.25f; }
    @Override protected int getElementCount() { return GrassConfig.cattail.cattailsPerBlock; }

    @Override
    protected int buildTemplate(List<float[]> out) {
        int n = getElementCount();
        int perPlant = 0;
        for (int i = 0; i < n; i++) {
            int before = out.size();
            tube(out, i, 0f, STEM_SIDES, new float[]{0f, 1f});
            tube(out, i, 1f, HEAD_SIDES, HEAD_RINGS);
            // spike: cone to a point
            for (int s = 0; s < SPIKE_SIDES; s++) {
                float a0 = (float) s / SPIKE_SIDES, a1 = (float) (s + 1) / SPIKE_SIDES;
                out.add(new float[]{i, 2f, 0f, a0});
                out.add(new float[]{i, 2f, 0f, a1});
                out.add(new float[]{i, 2f, 1f, (a0 + a1) * 0.5f});
            }
            for (int l = 0; l < LEAVES; l++) {
                float part = 3f + l;
                for (int s = 0; s < LEAF_SEGMENTS; s++) {
                    float t0 = (float) s / LEAF_SEGMENTS, t1 = (float) (s + 1) / LEAF_SEGMENTS;
                    quad(out, i, part, t0, t1, -1f, 1f);
                }
            }
            perPlant = out.size() - before;
        }
        return perPlant;
    }

    private static void tube(List<float[]> out, float id, float part, int sides, float[] rings) {
        for (int r = 0; r < rings.length - 1; r++) {
            for (int s = 0; s < sides; s++) {
                quad(out, id, part, rings[r], rings[r + 1], (float) s / sides, (float) (s + 1) / sides);
            }
        }
    }

    /** Two triangles spanning t0..t1 along the part and w0..w1 across it. */
    private static void quad(List<float[]> out, float id, float part, float t0, float t1, float w0, float w1) {
        out.add(new float[]{id, part, t0, w0});
        out.add(new float[]{id, part, t0, w1});
        out.add(new float[]{id, part, t1, w0});
        out.add(new float[]{id, part, t1, w0});
        out.add(new float[]{id, part, t0, w1});
        out.add(new float[]{id, part, t1, w1});
    }

    @Override
    protected void resolveLocations() {
        aLocalPos = attrib("aLocalPos");
        aColor = attrib("aColor");
        aLight = attrib("aLight");
        uBaseHeight = loc("BaseHeight");
        uHeadSize = loc("HeadSize");
        uSwayStrength = loc("SwayStrength");
        uInteraction = loc("Interaction");
    }

    @Override
    protected void uploadCustomUniforms() {
        if (uBaseHeight >= 0) GL20.glUniform1f(uBaseHeight, GrassConfig.cattail.baseHeight);
        if (uHeadSize >= 0) GL20.glUniform1f(uHeadSize, GrassConfig.cattail.headSize);
        if (uSwayStrength >= 0) GL20.glUniform1f(uSwayStrength, GrassConfig.cattail.swayStrength);
        if (uInteraction >= 0) GL20.glUniform1f(uInteraction, GrassConfig.grass.playerInteraction ? 1f : 0f);
    }

    @Override
    protected void bindInstanceAttribs() {
        instanceAttrib(aLocalPos, 3, FLOATS, 0);
        instanceAttrib(aColor, 3, FLOATS, 3);
        instanceAttrib(aLight, 2, FLOATS, 6);
    }

    @Override
    protected void unbindInstanceAttribs() {
        disableInstanceAttribs(aLocalPos, aColor, aLight);
    }

    /**
     * Cattails grow in stands: a smooth noise field decides where the clumps are, the clump core is
     * dense and the edges get ragged, and there is open water in between. Deterministic per block.
     */
    static boolean inStand(int wx, int wz, float density) {
        // Big patches (~10 blocks) broken up by a finer octave (~4 blocks)
        float n = valueNoise(wx / 10.0f, wz / 10.0f, 0x1A2B) * 0.7f
                + valueNoise(wx / 4.0f, wz / 4.0f, 0x3C4D) * 0.3f;
        // density 0.12 (default) → roughly one fifth of the shallows sit inside a stand
        float threshold = 0.82f - (float) Math.sqrt(Math.max(density, 0f)) * 0.42f;
        if (n <= threshold) return false;
        float fill = FrameEnv.smoothstep(threshold, threshold + 0.1f, n);
        return hash01(wx, wz, 0x5E6F) < 0.15f + 0.8f * fill;
    }

    private static float valueNoise(float x, float z, int salt) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        float fx = x - ix, fz = z - iz;
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float a = hash01(ix, iz, salt), b = hash01(ix + 1, iz, salt);
        float c = hash01(ix, iz + 1, salt), d = hash01(ix + 1, iz + 1, salt);
        return FrameEnv.lerp(FrameEnv.lerp(a, b, fx), FrameEnv.lerp(c, d, fx), fz);
    }

    /** Well-mixed hash (splitmix64 finaliser): no directional patterns. */
    private static float hash01(int x, int z, int salt) {
        long h = ((long) x * 0x9E3779B97F4A7C15L) ^ ((long) z * 0xC2B2AE3D27D4EB4FL) ^ ((long) salt << 32);
        h ^= h >>> 30;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 27;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 40) / (float) (1L << 24);
    }

    @Override
    protected int buildChunk(World world, Chunk chunk, ByteBuffer bytes, VegetationChunk target) {
        FloatBuffer out = bytes.asFloatBuffer();
        int baseX = chunk.x << 4, baseZ = chunk.z << 4;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int maxY = Math.min(chunk.getTopFilledSegment() + 16, world.getHeight() - 2);
        float density = GrassConfig.cattail.cattailDensity;
        int count = 0;

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = baseX + lx, wz = baseZ + lz;
                pos.setPos(wx, 64, wz);
                Biome biome = world.getBiome(pos);
                if (!BiomeDictionary.hasType(biome, BiomeDictionary.Type.SWAMP)
                        && !BiomeDictionary.hasType(biome, BiomeDictionary.Type.RIVER)) continue;

                if (!inStand(wx, wz, density)) continue;

                for (int y = 1; y < maxY; y++) {
                    IBlockState ground = chunk.getBlockState(lx, y, lz);
                    Material gm = ground.getMaterial();
                    if (!ground.isOpaqueCube() && gm != Material.GROUND && gm != Material.GRASS) continue;
                    if (chunk.getBlockState(lx, y + 1, lz).getMaterial() != Material.WATER) continue;
                    if (chunk.getBlockState(lx, y + 2, lz).getMaterial() != Material.AIR) continue;
                    if (count >= 4096) return count;

                    pos.setPos(wx, y + 2, wz);
                    int c = world.getCombinedLight(pos, 0);
                    int color = BiomeColorHelper.getFoliageColorAtPos(world, pos);

                    out.put(lx).put(y + 1).put(lz);
                    out.put(((color >> 16) & 0xFF) / 255f).put(((color >> 8) & 0xFF) / 255f).put((color & 0xFF) / 255f);
                    out.put(c & 0xFFFF).put((c >> 16) & 0xFFFF);
                    target.includeY(y + 1);
                    count++;
                }
            }
        }
        return count;
    }
}

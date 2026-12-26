package com.electrifiedded.archaiclib.hyg;

import net.minecraft.block.BlockLeaves;
import net.minecraft.block.material.Material;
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

/** Leafy vines hanging from jungle canopies. */
public class VineRenderer extends AbstractVegetationRenderer {

    private static final int FLOATS = 9; // pos(3) length(1) light(2) color(3)
    private static final int SEGMENTS = 8;
    private static final int LEAVES = 7; // must match LEAVES in vine.vert

    private int aLocalPos, aVineLength, aLight, aColor;
    private int uThickness, uStrandCount, uSwayStrength, uFiberDetail, uInteraction;

    @Override public boolean isEnabled() { return GrassConfig.vine.enableVines; }
    @Override protected String getShaderName() { return "vine"; }
    @Override protected int getDrawMode() { return GL11.GL_TRIANGLES; }
    @Override protected int getBytesPerInstance() { return FLOATS * 4; }
    @Override protected float getMinDensity() { return 0.5f; }
    @Override protected float getMaxPlantHeight() { return 1.0f; }
    @Override protected float getMaxHangDepth() { return GrassConfig.vine.maxLength + 1f; }
    @Override protected int getElementCount() {
        return GrassConfig.vine.vinesPerBlock * GrassConfig.vine.strandCount;
    }

    @Override
    protected int buildTemplate(List<float[]> out) {
        int n = getElementCount();
        int perStrand = 0;
        for (int i = 0; i < n; i++) {
            int before = out.size();
            for (int s = 0; s < SEGMENTS; s++) {
                float t0 = (float) s / SEGMENTS, t1 = (float) (s + 1) / SEGMENTS;
                out.add(new float[]{i, 0f, t0, -1f});
                out.add(new float[]{i, 0f, t0, 1f});
                out.add(new float[]{i, 0f, t1, -1f});
                out.add(new float[]{i, 0f, t1, -1f});
                out.add(new float[]{i, 0f, t0, 1f});
                out.add(new float[]{i, 0f, t1, 1f});
            }
            for (int k = 0; k < LEAVES; k++) {
                // diamond leaf: corners 0 (stem), 1 (left), 2 (tip), 3 (right)
                for (int corner : new int[]{0, 1, 2, 0, 2, 3}) {
                    out.add(new float[]{i, 1f, k, corner});
                }
            }
            perStrand = out.size() - before;
        }
        return perStrand;
    }

    @Override
    protected void resolveLocations() {
        aLocalPos = attrib("aLocalPos");
        aVineLength = attrib("aVineLength");
        aLight = attrib("aLight");
        aColor = attrib("aColor");
        uThickness = loc("Thickness");
        uStrandCount = loc("StrandCount");
        uSwayStrength = loc("SwayStrength");
        uFiberDetail = loc("FiberDetail");
        uInteraction = loc("Interaction");
    }

    @Override
    protected void uploadCustomUniforms() {
        GrassConfig.VineSettings v = GrassConfig.vine;
        if (uThickness >= 0) GL20.glUniform1f(uThickness, v.thickness);
        if (uStrandCount >= 0) GL20.glUniform1f(uStrandCount, v.strandCount);
        if (uSwayStrength >= 0) GL20.glUniform1f(uSwayStrength, v.swayStrength);
        if (uFiberDetail >= 0) GL20.glUniform1f(uFiberDetail, v.fiberDetail);
        if (uInteraction >= 0) GL20.glUniform1f(uInteraction, GrassConfig.grass.playerInteraction ? 1f : 0f);
    }

    @Override
    protected void bindInstanceAttribs() {
        instanceAttrib(aLocalPos, 3, FLOATS, 0);
        instanceAttrib(aVineLength, 1, FLOATS, 3);
        instanceAttrib(aLight, 2, FLOATS, 4);
        instanceAttrib(aColor, 3, FLOATS, 6);
    }

    @Override
    protected void unbindInstanceAttribs() {
        disableInstanceAttribs(aLocalPos, aVineLength, aLight, aColor);
    }

    @Override
    protected int buildChunk(World world, Chunk chunk, ByteBuffer bytes, VegetationChunk target) {
        FloatBuffer out = bytes.asFloatBuffer();
        int baseX = chunk.x << 4, baseZ = chunk.z << 4;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        pos.setPos(baseX + 8, 64, baseZ + 8);
        Biome biome = world.getBiome(pos);
        if (!BiomeDictionary.hasType(biome, BiomeDictionary.Type.JUNGLE)) return 0;

        int maxY = Math.min(chunk.getTopFilledSegment() + 16, world.getHeight() - 1);
        int maxDrop = (int) GrassConfig.vine.maxLength;
        float minLen = GrassConfig.vine.minLength;
        int count = 0;

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = baseX + lx, wz = baseZ + lz;
                for (int y = maxY; y > 1; y--) {
                    if (!(chunk.getBlockState(lx, y, lz).getBlock() instanceof BlockLeaves)) continue;
                    if (chunk.getBlockState(lx, y - 1, lz).getMaterial() != Material.AIR) continue;

                    int drop = 0;
                    for (int d = 1; d <= maxDrop && y - d > 0; d++) {
                        if (chunk.getBlockState(lx, y - d, lz).getMaterial() != Material.AIR) break;
                        drop++;
                    }
                    if (drop < minLen) continue;

                    long seed = (long) wx * 31337L + (long) y * 3133L + (long) wz * 313L;
                    seed = seed * 6364136223846793005L + 1442695040888963407L;
                    float chance = ((seed >>> 33) & 0x7FFFFFFFL) / (float) 0x7FFFFFFFL;
                    if (chance > 0.15f) continue;
                    if (count >= 4096) return count;

                    pos.setPos(wx, Math.max(y - 2, 0), wz);
                    int c = world.getCombinedLight(pos, 0);
                    pos.setPos(wx, y, wz);
                    int color = BiomeColorHelper.getFoliageColorAtPos(world, pos);

                    out.put(lx).put(y).put(lz);
                    out.put(drop);
                    out.put(c & 0xFFFF).put((c >> 16) & 0xFFFF);
                    out.put(((color >> 16) & 0xFF) / 255f).put(((color >> 8) & 0xFF) / 255f).put((color & 0xFF) / 255f);
                    target.includeY(y);
                    count++;
                }
            }
        }
        return count;
    }
}

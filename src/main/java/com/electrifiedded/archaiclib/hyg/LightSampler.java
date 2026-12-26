package com.electrifiedded.archaiclib.hyg;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.nio.ByteBuffer;

/**
 * Vanilla-style smooth lighting for vegetation: light at the four top corners of a block,
 * averaged over the (non-opaque) blocks that share each corner. Values are lightmap
 * coordinates (level * 16, 0..240).
 */
final class LightSampler {
    private final World world;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final float[] block = new float[9];
    private final float[] sky = new float[9];
    private final boolean[] valid = new boolean[9];

    LightSampler(World world) {
        this.world = world;
    }

    /** Writes 4 block-light corners then 4 sky-light corners (x0z0, x1z0, x0z1, x1z1), one byte each. */
    void sampleCorners(int x, int y, int z, ByteBuffer out) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int i = (dz + 1) * 3 + (dx + 1);
                pos.setPos(x + dx, y, z + dz);
                boolean center = dx == 0 && dz == 0;
                if (!center && world.getBlockState(pos).isOpaqueCube()) {
                    valid[i] = false;
                    continue;
                }
                int c = world.getCombinedLight(pos, 0);
                block[i] = c & 0xFFFF;
                sky[i] = (c >> 16) & 0xFFFF;
                valid[i] = true;
            }
        }
        float b00 = corner(block, 0, 0), b10 = corner(block, 1, 0), b01 = corner(block, 0, 1), b11 = corner(block, 1, 1);
        float s00 = corner(sky, 0, 0), s10 = corner(sky, 1, 0), s01 = corner(sky, 0, 1), s11 = corner(sky, 1, 1);
        out.put((byte) b00).put((byte) b10).put((byte) b01).put((byte) b11);
        out.put((byte) s00).put((byte) s10).put((byte) s01).put((byte) s11);
    }

    /** Average of the 2x2 cells touching corner (cx, cz) of the centre cell. */
    private float corner(float[] v, int cx, int cz) {
        float sum = 0f;
        int n = 0;
        for (int dz = 0; dz <= 1; dz++) {
            for (int dx = 0; dx <= 1; dx++) {
                int i = (cz + dz) * 3 + (cx + dx);
                if (valid[i]) {
                    sum += v[i];
                    n++;
                }
            }
        }
        return n > 0 ? sum / n : v[4];
    }
}

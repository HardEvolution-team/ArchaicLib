package com.electrifiedded.archaiclib.legacy.client;

import com.electrifiedded.archaiclib.v1710.api.client.IIcon;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

import java.util.function.Predicate;

/**
 * The common 1.7 "47 tile" connected texture scheme (glass mods): for the face {@code side} the 8 surrounding blocks in
 * that face's plane are sampled (row by row, top-left first, as seen on the face), the 8 bits index a 256 entry table that
 * names one of 47 tile textures {@code <name>_0 .. <name>_46}. Call it from a 1.7 {@code getIcon(world, x, y, z, side)}
 * override of a {@link com.electrifiedded.archaiclib.legacy.block.LegacyBlock}.
 */
public final class LegacyConnectedTextures {
    private LegacyConnectedTextures() {}

    public static final int TILES = 47;

    /** Mask (bit 7 = first neighbour) -> tile index. */
    private static final int[] TILE = {
            0, 0, 12, 12, 0, 0, 12, 12, 1, 1, 4, 13, 1, 1, 4, 13, 3, 3, 5, 5, 3, 3, 15, 15, 2, 2, 7, 31, 2, 2, 29, 14,
            0, 0, 12, 12, 0, 0, 12, 12, 1, 1, 4, 13, 1, 1, 4, 13, 3, 3, 5, 5, 3, 3, 15, 15, 2, 2, 7, 31, 2, 2, 29, 14,
            36, 36, 24, 24, 36, 36, 24, 24, 16, 16, 6, 28, 16, 16, 6, 28, 17, 17, 19, 19, 17, 17, 43, 43, 18, 18, 46, 9, 18, 18, 21, 22,
            36, 36, 24, 24, 36, 36, 24, 24, 37, 37, 30, 25, 37, 37, 30, 25, 17, 17, 19, 19, 17, 17, 43, 43, 40, 40, 8, 23, 40, 40, 34, 45,
            0, 0, 12, 12, 0, 0, 12, 12, 1, 1, 4, 13, 1, 1, 4, 13, 3, 3, 5, 5, 3, 3, 15, 15, 2, 2, 7, 31, 2, 2, 29, 14,
            0, 0, 12, 12, 0, 0, 12, 12, 1, 1, 4, 13, 1, 1, 4, 13, 3, 3, 5, 5, 3, 3, 15, 15, 2, 2, 7, 31, 2, 2, 29, 14,
            36, 36, 24, 24, 36, 36, 24, 24, 16, 16, 6, 28, 16, 16, 6, 28, 39, 39, 41, 41, 39, 39, 27, 27, 42, 42, 20, 35, 42, 42, 10, 44,
            36, 36, 24, 24, 36, 36, 24, 24, 37, 37, 30, 25, 37, 37, 30, 25, 39, 39, 41, 41, 39, 39, 27, 27, 38, 38, 11, 33, 38, 38, 32, 26
    };

    /** Tile index 0..46 for the face {@code side} of the block at x,y,z; neighbours count when {@code same} accepts them. */
    public static int tile(IBlockAccess world, int x, int y, int z, int side, Predicate<Block> same) {
        int[][] off = offsets(side);
        int mask = 0;
        for (int[] o : off) {
            mask <<= 1;
            if (same.test(world.getBlockState(new BlockPos(x + o[0], y + o[1], z + o[2])).getBlock())) mask |= 1;
        }
        return mask > 0 && mask < TILE.length ? TILE[mask] : 0;
    }

    public static int tile(IBlockAccess world, int x, int y, int z, int side, Block block) {
        return tile(world, x, y, z, side, b -> b == block);
    }

    /** Picks the icon from a 47 entry array. */
    public static IIcon icon(IIcon[] icons, IBlockAccess world, int x, int y, int z, int side, Block block) {
        return icons[tile(world, x, y, z, side, block)];
    }

    private static int[][] offsets(int side) {
        switch (side) {
            case 0: case 1:
                return new int[][]{{-1, 0, -1}, {0, 0, -1}, {1, 0, -1}, {-1, 0, 0}, {1, 0, 0}, {-1, 0, 1}, {0, 0, 1}, {1, 0, 1}};
            case 2: case 3: {
                int l = side == 2 ? 1 : -1, r = -l;
                return new int[][]{{l, 1, 0}, {0, 1, 0}, {r, 1, 0}, {l, 0, 0}, {r, 0, 0}, {l, -1, 0}, {0, -1, 0}, {r, -1, 0}};
            }
            default: {
                int l = side == 5 ? 1 : -1, r = -l;
                return new int[][]{{0, 1, l}, {0, 1, 0}, {0, 1, r}, {0, 0, l}, {0, 0, r}, {0, -1, l}, {0, -1, 0}, {0, -1, r}};
            }
        }
    }
}

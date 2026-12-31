package com.electrifiedded.archaiclib.modern.sublevel;

import net.minecraft.util.math.BlockPos;

/**
 * The far corner of a world where the blocks of sub-levels really are: 128x128 plots of 128x128 chunks. Nothing is
 * generated there.
 */
public final class PlotGrid {
    private PlotGrid() {}

    public static final int SIDE = 128, PLOT_CHUNKS = 128, ORIGIN_CHUNK = 10000 * PLOT_CHUNKS;

    public static boolean isPlotChunk(int x, int z) {
        return x >= ORIGIN_CHUNK && z >= ORIGIN_CHUNK && x < ORIGIN_CHUNK + SIDE * PLOT_CHUNKS && z < ORIGIN_CHUNK + SIDE * PLOT_CHUNKS;
    }

    public static boolean isPlot(BlockPos pos) { return isPlotChunk(pos.getX() >> 4, pos.getZ() >> 4); }

    static int plotOfChunk(int x, int z) { return (x - ORIGIN_CHUNK) / PLOT_CHUNKS + (z - ORIGIN_CHUNK) / PLOT_CHUNKS * SIDE; }

    /** the middle of a plot, where assembled blocks are put */
    static BlockPos centre(int plot) {
        int x = ORIGIN_CHUNK + plot % SIDE * PLOT_CHUNKS + PLOT_CHUNKS / 2, z = ORIGIN_CHUNK + plot / SIDE * PLOT_CHUNKS + PLOT_CHUNKS / 2;
        return new BlockPos((x << 4) + 8, 128, (z << 4) + 8);
    }
}

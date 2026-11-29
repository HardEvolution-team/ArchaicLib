package com.electrifiedded.archaiclib.legacy.world;

import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;

/**
 * 1.7 world-gen guards. {@code IChunkProvider.chunkExists(x, z)} meant "chunk is loaded" and mods used it to avoid
 * cascading generation; in 1.12 that is {@link IChunkProvider#getLoadedChunk} != null. The 1.7 IWorldGenerator got
 * the chunk generator as an IChunkProvider too; 1.12 passes an {@link IChunkGenerator}, which cannot answer that, and
 * populate already runs only with the neighbours present, so that overload says true.
 */
public final class LegacyGenUtil {
    private LegacyGenUtil() {}

    public static boolean chunkLoaded(IChunkProvider p, int cx, int cz) {
        return p != null && p.getLoadedChunk(cx, cz) != null;
    }

    public static boolean chunkLoaded(IChunkGenerator g, int cx, int cz) {
        return true;
    }

    public static boolean chunkLoaded(World w, int cx, int cz) {
        return w != null && w.getChunkProvider().getLoadedChunk(cx, cz) != null;
    }
}

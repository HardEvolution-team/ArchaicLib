package com.electrifiedded.archaiclib.haev.api.multiblock.client.scene;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal in-memory chunk provider for {@link DummyWorld}. Ported from GregTech's
 * {@code DummyChunkProvider}; backs the offscreen preview world. Uses a plain HashMap keyed by
 * packed chunk coords instead of GT's fastutil/netty maps to avoid extra deps.
 */
public class DummyChunkProvider implements IChunkProvider {

    private final World world;
    private final Map<Long, Chunk> loadedChunks = new HashMap<>();

    public DummyChunkProvider(World world) {
        this.world = world;
    }

    @Nullable
    @Override
    public Chunk getLoadedChunk(int x, int z) {
        return loadedChunks.get(ChunkPos.asLong(x, z));
    }

    @Nonnull
    @Override
    public Chunk provideChunk(int x, int z) {
        return loadedChunks.computeIfAbsent(ChunkPos.asLong(x, z), k -> new Chunk(world, x, z));
    }

    @Override
    public boolean tick() {
        for (Chunk chunk : loadedChunks.values()) {
            chunk.onTick(false);
        }
        return !loadedChunks.isEmpty();
    }

    @Nonnull
    @Override
    public String makeString() {
        return "Dummy";
    }

    @Override
    public boolean isChunkGeneratedAt(int x, int z) {
        return true;
    }
}

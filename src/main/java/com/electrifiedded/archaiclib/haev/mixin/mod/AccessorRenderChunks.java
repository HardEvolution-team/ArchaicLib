package com.electrifiedded.archaiclib.haev.mixin.mod;

import net.minecraft.client.renderer.ChunkRenderContainer;
import net.minecraft.client.renderer.chunk.RenderChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ChunkRenderContainer.class)
public interface AccessorRenderChunks {
    @Accessor("renderChunks") List<RenderChunk> haev$renderChunks();
}

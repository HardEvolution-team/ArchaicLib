package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.modern.sublevel.PlotGrid;
import com.electrifiedded.archaiclib.modern.sublevel.SubLevels;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.init.Biomes;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraft.world.gen.IChunkGenerator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;

/** Plots of sub-levels are empty instead of generated, and stay loaded while their sub-level lives. */
@Mixin(ChunkProviderServer.class)
public abstract class SubLevelChunkProviderMixin {
    @Shadow @Final public WorldServer world;

    @WrapOperation(method = "provideChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/gen/IChunkGenerator;generateChunk(II)Lnet/minecraft/world/chunk/Chunk;"))
    private Chunk archaiclib$emptyPlot(IChunkGenerator generator, int x, int z, Operation<Chunk> original) {
        if (!PlotGrid.isPlotChunk(x, z)) return original.call(generator, x, z);
        Chunk chunk = new Chunk(world, x, z);
        Arrays.fill(chunk.getBiomeArray(), (byte) Biome.getIdForBiome(Biomes.PLAINS));
        chunk.generateSkylightMap();
        chunk.setTerrainPopulated(true);
        chunk.setLightPopulated(true);
        return chunk;
    }

    @Inject(method = "queueUnload", at = @At("HEAD"), cancellable = true)
    private void archaiclib$keepPlot(Chunk chunk, CallbackInfo ci) {
        if (PlotGrid.isPlotChunk(chunk.x, chunk.z) && SubLevels.keeps(world, chunk.x, chunk.z)) ci.cancel();
    }
}

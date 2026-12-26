package com.electrifiedded.archaiclib.haev.api.multiblock.client.scene;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.GameType;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import net.minecraftforge.fml.relauncher.FMLLaunchHandler;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * A fake, non-persistent {@link World} used only to hold and render preview blocks offscreen.
 * Ported from GregTech's {@code api.util.world.DummyWorld}, trimmed of GT's Mods/Alfheim
 * lighting integration (not present in this pack). All neighbour-notification and render-update
 * hooks are no-ops so building the preview never fires Forge events.
 */
public class DummyWorld extends World {

    private static final WorldSettings DEFAULT_SETTINGS = new WorldSettings(
            1L, GameType.SURVIVAL, true, false, WorldType.DEFAULT);

    public DummyWorld() {
        super(new DummySaveHandler(), new WorldInfo(DEFAULT_SETTINGS, "DummyServer"), new WorldProviderSurface(),
                new Profiler(), false);
        this.provider.setDimension(Integer.MAX_VALUE);
        int providerDim = this.provider.getDimension();
        this.provider.setWorld(this);
        this.provider.setDimension(providerDim);
        this.chunkProvider = this.createChunkProvider();
        this.calculateInitialSkylight();
        this.calculateInitialWeather();
        this.getWorldBorder().setSize(30000000);
        // checkLightFor uses lightUpdateBlockList; null it out and short-circuit lighting below.
        ObfuscationReflectionHelper.setPrivateValue(World.class, this, null,
                FMLLaunchHandler.isDeobfuscatedEnvironment() ? "lightUpdateBlockList" : "field_72994_J");
    }

    @Override
    public void notifyNeighborsRespectDebug(@Nonnull BlockPos pos, @Nonnull Block blockType, boolean p3) {}

    @Override
    public void notifyNeighborsOfStateChange(@Nonnull BlockPos pos, @Nonnull Block blockType, boolean updateObservers) {}

    @Override
    public void notifyNeighborsOfStateExcept(@Nonnull BlockPos pos, @Nonnull Block blockType,
                                             @Nonnull EnumFacing skipSide) {}

    @Override
    public void markAndNotifyBlock(@Nonnull BlockPos pos, @Nullable Chunk chunk, @Nonnull IBlockState oldState,
                                   @Nonnull IBlockState newState, int flags) {}

    @Override
    public void notifyBlockUpdate(@Nonnull BlockPos pos, @Nonnull IBlockState oldState, @Nonnull IBlockState newState,
                                  int flags) {}

    @Override
    public void markBlockRangeForRenderUpdate(@Nonnull BlockPos min, @Nonnull BlockPos max) {}

    @Override
    public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {}

    @Override
    public void updateObservingBlocksAt(@Nonnull BlockPos pos, @Nonnull Block blockType) {}

    @Nonnull
    @Override
    protected IChunkProvider createChunkProvider() {
        return new DummyChunkProvider(this);
    }

    @Override
    protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
        return chunkProvider.isChunkGeneratedAt(x, z);
    }

    @Override
    public boolean checkLightFor(@Nonnull EnumSkyBlock lightType, @Nonnull BlockPos pos) {
        return true;
    }

    /**
     * Full-bright preview lighting. Block rendering bakes {@code getCombinedLight} into the
     * vertex lightmap; a dummy world has no light propagation, so without this every block —
     * and especially the top faces — renders pitch black. 0xF000F0 = max sky+block light.
     */
    @Override
    public int getCombinedLight(@Nonnull BlockPos pos, int lightValue) {
        return 0xF000F0;
    }

    @Override
    public float getLightBrightness(@Nonnull BlockPos pos) {
        return 1.0F;
    }
}

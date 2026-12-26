package com.electrifiedded.archaiclib.hyg;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IWorldEventListener;
import net.minecraft.world.World;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

import javax.annotation.Nullable;

/**
 * Listens for block and light changes on the client world and marks the affected vegetation
 * chunks dirty. Rebuilds are spread over frames by the renderers' build budget.
 */
@Mod.EventBusSubscriber(value = Side.CLIENT, modid = Tags.MOD_ID)
public class BlockChangeWatcher {

    private static IWorldEventListener listener;
    private static World boundWorld;

    private static void dirtyAround(int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        VegetationPipeline.markChunkDirty(cx, cz);
        // Smooth lighting reads one block into neighbouring chunks
        int lx = x & 15, lz = z & 15;
        if (lx == 0) VegetationPipeline.markChunkDirty(cx - 1, cz);
        if (lx == 15) VegetationPipeline.markChunkDirty(cx + 1, cz);
        if (lz == 0) VegetationPipeline.markChunkDirty(cx, cz - 1);
        if (lz == 15) VegetationPipeline.markChunkDirty(cx, cz + 1);
    }

    @SubscribeEvent
    public static void onWorldLoad(WorldEvent.Load event) {
        if (!event.getWorld().isRemote) return;
        final World world = event.getWorld();
        boundWorld = world;
        if (listener == null) {
            listener = new IWorldEventListener() {
                @Override
                public void notifyBlockUpdate(World w, BlockPos pos, IBlockState oldState, IBlockState newState, int flags) {
                    if (w != boundWorld || oldState == newState) return;
                    dirtyAround(pos.getX(), pos.getZ());
                }

                @Override
                public void notifyLightSet(BlockPos pos) {
                    dirtyAround(pos.getX(), pos.getZ());
                }

                @Override
                public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {
                    for (int cx = x1 >> 4; cx <= x2 >> 4; cx++)
                        for (int cz = z1 >> 4; cz <= z2 >> 4; cz++)
                            VegetationPipeline.markChunkDirty(cx, cz);
                }

                @Override public void playSoundToAllNearExcept(@Nullable EntityPlayer p, SoundEvent s, SoundCategory c, double x, double y, double z, float v, float pi) {}
                @Override public void playRecord(SoundEvent s, BlockPos p) {}
                @Override public void spawnParticle(int id, boolean ig, double x, double y, double z, double xs, double ys, double zs, int... pr) {}
                @Override public void spawnParticle(int id, boolean ig, boolean mp, double x, double y, double z, double xs, double ys, double zs, int... pr) {}
                @Override public void onEntityAdded(Entity e) {}
                @Override public void onEntityRemoved(Entity e) {}
                @Override public void broadcastSound(int id, BlockPos p, int d) {}
                @Override public void playEvent(EntityPlayer p, int t, BlockPos bp, int d) {}
                @Override public void sendBlockBreakProgress(int b, BlockPos p, int pr) {}
            };
        }
        world.addEventListener(listener);
    }

    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (!event.getWorld().isRemote) return;
        if (event.getWorld() != boundWorld) return;
        if (listener != null) boundWorld.removeEventListener(listener);
        boundWorld = null;
        // Drop all cached vegetation so a fresh world rebuilds from scratch
        VegetationPipeline.clear();
    }
}

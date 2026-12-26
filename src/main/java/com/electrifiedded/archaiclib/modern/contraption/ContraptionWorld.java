/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.chunk.IChunkProvider;

import javax.annotation.Nullable;
import java.util.*;

/** The blocks of a contraption as a world, for models, shapes and tiles. Light is that of the place in the real world. */
public class ContraptionWorld extends World {
    final World real;
    private final Contraption c;
    private final Map<BlockPos, TileEntity> tiles = new HashMap<>();
    private final Set<BlockPos> none = new HashSet<>();

    ContraptionWorld(World real, Contraption c) {
        super(real.getSaveHandler(), real.getWorldInfo(), real.provider, new Profiler(), real.isRemote);
        this.real = real;
        this.c = c;
    }

    @Override public IBlockState getBlockState(BlockPos p) { MovedBlock b = c.blocks.get(p); return b == null ? Blocks.AIR.getDefaultState() : b.state; }
    @Nullable public IBlockState visible(MovedBlock b) { return c.visible(b); }
    @Override public boolean isAirBlock(BlockPos p) { return !c.blocks.containsKey(p); }

    /** made once from the saved data; on the server it holds the contents on the way */
    @Nullable
    @Override
    public TileEntity getTileEntity(BlockPos p) {
        TileEntity t = tiles.get(p);
        if (t != null || none.contains(p)) return t;
        MovedBlock b = c.blocks.get(p);
        if (b != null && b.state.getBlock().hasTileEntity(b.state)) {
            try {
                t = b.state.getBlock().createTileEntity(this, b.state);
                if (t != null) {
                    t.setWorld(this);
                    t.setPos(b.pos);
                    if (b.nbt != null) {
                        net.minecraft.nbt.NBTTagCompound n = b.nbt.copy();
                        n.setInteger("x", b.pos.getX()); n.setInteger("y", b.pos.getY()); n.setInteger("z", b.pos.getZ());
                        if (n.hasKey("MovedOrigin") && n.hasKey("Controller")) n.setLong("Controller", n.getLong("MovedOrigin"));
                        t.readFromNBT(n);
                    }
                }
            } catch (RuntimeException e) {
                org.apache.logging.log4j.LogManager.getLogger("ArchaicLib/Contraption").warn("tile of {} does not work on a contraption: {}", b.state, e.toString());
                t = null;
            }
        }
        if (t == null) none.add(p.toImmutable()); else tiles.put(b.pos, t);
        return t;
    }
    @Nullable TileEntity known(BlockPos p) { return tiles.get(p); }
    void forget(BlockPos p) { tiles.remove(p); none.remove(p); }

    private BlockPos out(BlockPos p) { return c.entity == null ? p : new BlockPos(c.entity.toWorld(new Vec3d(p.getX() + .5, p.getY() + .5, p.getZ() + .5), 1)); }
    @Override public int getCombinedLight(BlockPos p, int least) { return c.entity == null ? 0xF000F0 : real.getCombinedLight(out(p), least); }
    @Override public int getLight(BlockPos p) { return c.entity == null ? 15 : real.getLight(out(p)); }
    @Override public int getLight(BlockPos p, boolean n) { return c.entity == null ? 15 : real.getLight(out(p), n); }
    @Override public int getLightFor(EnumSkyBlock t, BlockPos p) { return c.entity == null ? 15 : real.getLightFor(t, out(p)); }
    @Override public int getLightFromNeighborsFor(EnumSkyBlock t, BlockPos p) { return c.entity == null ? 15 : real.getLightFromNeighborsFor(t, out(p)); }
    @Override public float getLightBrightness(BlockPos p) { return c.entity == null ? 1 : real.getLightBrightness(out(p)); }
    @Override public net.minecraft.world.biome.Biome getBiome(BlockPos p) { return real.getBiome(out(p)); }
    @Override public net.minecraft.world.biome.Biome getBiomeForCoordsBody(BlockPos p) { return real.getBiomeForCoordsBody(out(p)); }

    @Override public boolean isSideSolid(BlockPos p, EnumFacing f) { return isSideSolid(p, f, false); }
    @Override public boolean isSideSolid(BlockPos p, EnumFacing f, boolean d) { return c.blocks.containsKey(p) && getBlockState(p).isSideSolid(this, p, f); }
    @Override public boolean isBlockLoaded(BlockPos p) { return true; }
    @Override public boolean isBlockLoaded(BlockPos p, boolean e) { return true; }
    @Override public boolean isAreaLoaded(BlockPos a, BlockPos b, boolean e) { return true; }
    @Override public boolean isAreaLoaded(BlockPos p, int r) { return true; }
    @Override public boolean isAreaLoaded(BlockPos p, int r, boolean e) { return true; }
    @Override protected boolean isChunkLoaded(int x, int z, boolean e) { return true; }
    @Override protected IChunkProvider createChunkProvider() { return null; }
    @Override public long getTotalWorldTime() { return real.getTotalWorldTime(); }
    @Override public long getWorldTime() { return real.getWorldTime(); }

    // nothing changes in here
    @Override public boolean setBlockState(BlockPos p, IBlockState s, int f) { return false; }
    @Override public boolean setBlockState(BlockPos p, IBlockState s) { return false; }
    @Override public boolean setBlockToAir(BlockPos p) { return false; }
    @Override public boolean destroyBlock(BlockPos p, boolean d) { return false; }
    @Override public void setTileEntity(BlockPos p, @Nullable TileEntity t) {}
    @Override public void removeTileEntity(BlockPos p) {}
    @Override public void markChunkDirty(BlockPos p, TileEntity t) {}
    @Override public void updateComparatorOutputLevel(BlockPos p, net.minecraft.block.Block b) {}
    @Override public void notifyBlockUpdate(BlockPos p, IBlockState a, IBlockState b, int f) {}
    @Override public void notifyNeighborsOfStateChange(BlockPos p, net.minecraft.block.Block b, boolean o) {}
    @Override public void addBlockEvent(BlockPos p, net.minecraft.block.Block b, int i, int j) {}
    @Override public void markBlockRangeForRenderUpdate(BlockPos a, BlockPos b) {}
    @Override public void markBlockRangeForRenderUpdate(int a, int b, int c, int d, int e, int f) {}
    @Override public boolean checkLight(BlockPos p) { return false; }
    @Override public boolean checkLightFor(EnumSkyBlock t, BlockPos p) { return false; }
    @Override public boolean spawnEntity(net.minecraft.entity.Entity e) { return false; }
    @Override public void playSound(@Nullable net.minecraft.entity.player.EntityPlayer p, double x, double y, double z, net.minecraft.util.SoundEvent s, net.minecraft.util.SoundCategory c, float v, float t) {}
    @Override public void playSound(@Nullable net.minecraft.entity.player.EntityPlayer p, BlockPos b, net.minecraft.util.SoundEvent s, net.minecraft.util.SoundCategory c, float v, float t) {}
    @Override public <T extends net.minecraft.entity.Entity> List<T> getEntitiesWithinAABB(Class<? extends T> k, AxisAlignedBB b, @Nullable com.google.common.base.Predicate<? super T> f) { return new ArrayList<>(); }
    @Override public List<net.minecraft.entity.Entity> getEntitiesInAABBexcluding(@Nullable net.minecraft.entity.Entity e, AxisAlignedBB b, @Nullable com.google.common.base.Predicate<? super net.minecraft.entity.Entity> f) { return new ArrayList<>(); }
    @Nullable @Override public net.minecraft.entity.Entity getEntityByID(int id) { return real.getEntityByID(id); }
}

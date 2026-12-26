/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import java.util.*;

/**
 * Takes blocks out of the world and puts them back without any of the hooks of 1.12 (breakBlock, onBlockAdded, drops):
 * a chest keeps its items, a belt does not fall apart. Call {@link #finish} once at the end.
 */
public final class RawBlocks {
    private final World world;
    private final Map<BlockPos, IBlockState> before = new LinkedHashMap<>();

    public RawBlocks(World w) { world = w; }

    public void set(BlockPos p, IBlockState s) {
        if (world.isOutsideBuildHeight(p)) return;
        Chunk c = world.getChunk(p);
        TileEntity t = c.getTileEntity(p, Chunk.EnumCreateEntityType.CHECK);
        if (t != null) world.removeTileEntity(p);
        ExtendedBlockStorage[] all = c.getBlockStorageArray();
        ExtendedBlockStorage e = all[p.getY() >> 4];
        if (e == Chunk.NULL_BLOCK_STORAGE) {
            if (s.getBlock() == Blocks.AIR) return;
            e = all[p.getY() >> 4] = new ExtendedBlockStorage(p.getY() >> 4 << 4, world.provider.hasSkyLight());
        }
        IBlockState old = e.get(p.getX() & 15, p.getY() & 15, p.getZ() & 15);
        before.putIfAbsent(p.toImmutable(), old);
        e.set(p.getX() & 15, p.getY() & 15, p.getZ() & 15, s);
        c.markDirty();
        if (s.getBlock().hasTileEntity(s)) {
            TileEntity n = s.getBlock().createTileEntity(world, s);
            if (n != null) world.setTileEntity(p, n);
        }
    }

    /** light, clients, neighbours */
    public void finish() {
        Set<Chunk> chunks = new LinkedHashSet<>();
        for (BlockPos p : before.keySet()) chunks.add(world.getChunk(p));
        for (Chunk c : chunks) c.generateSkylightMap();
        before.forEach((p, old) -> {
            IBlockState now = world.getBlockState(p);
            if (now != old) { world.checkLight(p); world.notifyBlockUpdate(p, old, now, 3); }
        });
        before.forEach((p, old) -> {
            IBlockState now = world.getBlockState(p);
            world.notifyNeighborsRespectDebug(p, now.getBlock() == Blocks.AIR ? old.getBlock() : now.getBlock(), true);
            if (now.hasComparatorInputOverride()) world.updateComparatorOutputLevel(p, now.getBlock());
            // what cannot stay here falls off by itself
            if (now.getBlock() != Blocks.AIR) now.neighborChanged(world, p, now.getBlock(), p);
        });
        before.clear();
    }
}

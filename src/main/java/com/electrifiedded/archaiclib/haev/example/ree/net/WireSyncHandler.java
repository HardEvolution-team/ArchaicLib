package com.electrifiedded.archaiclib.haev.example.ree.net;

import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.world.ChunkWatchEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.Set;

/**
 * Server → client sync glue for the free-wire store. Because wire is not a block, nothing syncs it
 * for us; this handler does two things:
 * <ul>
 *   <li>on an edit (via {@link ReeWireManager}'s sync sink), pushes the changed cell's full voxel
 *       set to every player tracking that chunk;</li>
 *   <li>on {@link ChunkWatchEvent.Watch} (a player starts seeing a chunk), pushes every wired cell
 *       in that chunk to that player, so wire appears as chunks load.</li>
 * </ul>
 * Registered on the server Forge bus, and installed as the manager's sync sink, from the bootstrap.
 */
public final class WireSyncHandler {

    /** Install this as {@link ReeWireManager}'s sync sink (called from bootstrap init). */
    public void install() {
        ReeWireManager.INSTANCE.setSyncSink(this::sendCellToWatchers);
    }

    /** Push one cell's voxels to everyone tracking its chunk. */
    private void sendCellToWatchers(World world, BlockPos pos) {
        if (world.isRemote || !(world instanceof WorldServer server)) return;
        Set<WireVoxel> voxels = ReeWireManager.INSTANCE.at(world, pos);
        ReeNetwork.WireCellMessage msg = new ReeNetwork.WireCellMessage(pos, voxels);
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        for (EntityPlayerMP p : server.getMinecraftServer().getPlayerList().getPlayers()) {
            if (p.world == world
                    && server.getPlayerChunkMap().isPlayerWatchingChunk(p, cx, cz)) {
                ReeNetwork.CHANNEL.sendTo(msg, p);
            }
        }
    }

    /** When a player starts watching a chunk, send them every wired cell inside it. */
    @SubscribeEvent
    public void onChunkWatch(ChunkWatchEvent.Watch event) {
        EntityPlayerMP player = event.getPlayer();
        World world = player.world;
        if (world.isRemote) return;
        WireStore store = ReeWireManager.INSTANCE.store(world);
        // Store is keyed by block pos; scan its positions and forward those in this chunk.
        for (long key : store.positions().toLongArray()) {
            BlockPos pos = BlockPos.fromLong(key);
            if ((pos.getX() >> 4) == event.getChunk().x && (pos.getZ() >> 4) == event.getChunk().z) {
                ReeNetwork.CHANNEL.sendTo(new ReeNetwork.WireCellMessage(pos, store.at(key)), player);
            }
        }
    }
}

package com.electrifiedded.archaiclib.modern.block;

import com.electrifiedded.archaiclib.modern.world.IRelayWorld;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

/** Ticking tile whose saved data is also what the client sees; {@link #sync} sends it once at the end of the tick. */
public abstract class TileModern extends TileEntity implements ITickable {
    private boolean syncPending;

    @Override
    public final void update() {
        if (world.isRemote) { clientTick(); return; }
        serverTick();
        if (!syncPending || isInvalid()) return;
        syncPending = false;
        if (world instanceof IRelayWorld) { ((IRelayWorld) world).relay(this); return; }
        PlayerChunkMapEntry e = ((WorldServer) world).getPlayerChunkMap().getEntry(pos.getX() >> 4, pos.getZ() >> 4);
        if (e != null) e.sendPacket(getUpdatePacket());
    }

    protected void serverTick() {}
    protected void clientTick() {}

    /** changed: save it and tell the clients; does not rebuild the chunk mesh */
    public void sync() {
        if (world == null || world.isRemote) return;
        syncPending = true;
        markDirty();
    }

    @Override public boolean shouldRefresh(World w, BlockPos p, IBlockState a, IBlockState b) { return a.getBlock() != b.getBlock(); }
    @Override public NBTTagCompound getUpdateTag() { return writeToNBT(new NBTTagCompound()); }
    @Override public SPacketUpdateTileEntity getUpdatePacket() { return new SPacketUpdateTileEntity(pos, 0, getUpdateTag()); }
    /** what the model depends on, for a tile that holds a part of the block state: a change from the server rebuilds the mesh */
    protected Object look() { return null; }
    @Override
    public void onDataPacket(NetworkManager m, SPacketUpdateTileEntity p) {
        Object was = look();
        readFromNBT(p.getNbtCompound());
        if (!java.util.Objects.equals(was, look())) world.markBlockRangeForRenderUpdate(pos, pos);
    }
}

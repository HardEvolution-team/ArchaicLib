package com.electrifiedded.archaiclib.haev.api.ree.wire;

import com.electrifiedded.archaiclib.haev.api.ree.network.ReeNetworkManager;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Base tile for anything that hosts REE {@link WireVoxel}s. Handles voxel storage, NBT round-trip,
 * client sync (so the {@code WireTileRenderer} can draw the pixels), and the
 * {@link ReeNetworkManager} registration lifecycle — mirroring {@code TileEnergyNodeBase}.
 *
 * <p>The pure pixel-wire block uses this directly; machine tiles that also expose sockets extend
 * {@link TileReeDeviceBase}, which adds terminals + circuit stamping on top.
 */
public class TileWireHostBase extends TileEntity implements IWireHost {

    /** Insertion-ordered so serialization + rendering are deterministic. */
    private final Set<WireVoxel> voxels = new LinkedHashSet<>();
    private boolean registered;

    @Override
    public net.minecraft.util.math.BlockPos wirePos() {
        return pos;
    }

    @Override
    public Set<WireVoxel> wireVoxels() {
        return Collections.unmodifiableSet(voxels);
    }

    // ------------------------------------------------------------------
    // Voxel mutation (server side; triggers a network rebuild + client resync)
    // ------------------------------------------------------------------

    /** Add a wire cell. Returns false if that exact cell (position+polarity) already exists. */
    public boolean addVoxel(WireVoxel voxel) {
        if (!voxels.add(voxel)) return false;
        onVoxelsChanged();
        return true;
    }

    /** Remove a wire cell. Returns false if it wasn't present. */
    public boolean removeVoxel(WireVoxel voxel) {
        if (!voxels.remove(voxel)) return false;
        onVoxelsChanged();
        return true;
    }

    public boolean isEmpty() {
        return voxels.isEmpty();
    }

    protected void onVoxelsChanged() {
        if (world == null || world.isRemote) return;
        markDirty();
        ReeNetworkManager.INSTANCE.markDirty(world);
        // Resend to clients so the renderer updates, and re-light/collision.
        world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
    }

    // ------------------------------------------------------------------
    // Network lifecycle
    // ------------------------------------------------------------------

    @Override
    public void onLoad() {
        super.onLoad();
        join();
    }

    @Override
    public void invalidate() {
        super.invalidate();
        leave();
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        leave();
    }

    private void join() {
        if (world != null && !world.isRemote && !registered) {
            ReeNetworkManager.INSTANCE.register(this);
            registered = true;
        }
    }

    private void leave() {
        if (world != null && !world.isRemote && registered) {
            ReeNetworkManager.INSTANCE.unregister(this);
            registered = false;
        }
    }

    // ------------------------------------------------------------------
    // NBT + client sync
    // ------------------------------------------------------------------

    protected void writeVoxels(NBTTagCompound tag) {
        int[] packed = new int[voxels.size()];
        byte[] contacts = new byte[voxels.size()];
        int i = 0;
        for (WireVoxel v : voxels) {
            packed[i] = v.packed() & 0xFFFF;
            contacts[i] = (byte) v.storedContacts();
            i++;
        }
        tag.setIntArray("Voxels", packed);
        tag.setByteArray("VoxelContacts", contacts);
    }

    protected void readVoxels(NBTTagCompound tag) {
        voxels.clear();
        int[] packed = tag.getIntArray("Voxels");
        byte[] contacts = tag.getByteArray("VoxelContacts");
        for (int i = 0; i < packed.length; i++) {
            // Old tile NBT had only packed coordinates; preserve its historical all-face sockets.
            int mask = i < contacts.length ? contacts[i] & 0xFF : WireVoxel.ALL_CONTACTS;
            voxels.add(WireVoxel.fromPacked((short) packed[i], mask));
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        writeVoxels(tag);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        readVoxels(tag);
    }

    // Full-tile sync packet so the client renderer knows every voxel.
    @Override
    public NBTTagCompound getUpdateTag() {
        return writeToNBT(new NBTTagCompound());
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 0, getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        readFromNBT(pkt.getNbtCompound());
    }
}

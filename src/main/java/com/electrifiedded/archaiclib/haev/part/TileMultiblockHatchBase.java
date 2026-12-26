package com.electrifiedded.archaiclib.haev.part;

import com.electrifiedded.archaiclib.haev.api.multiblock.IMultiblockPart;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Base tile-entity for GT-style multiblock hatches/parts, adapted to this mod's system. A
 * hatch stores a back-reference to its controller (see {@link IMultiblockPart}) so the
 * controller can find and aggregate it once the structure forms, and clears it when broken.
 *
 * <p>Concrete hatches add their payload: {@link TileEnergyInputHatch}/{@link
 * TileEnergyOutputHatch} bind to the IC2 EnergyNet, {@link TileItemHatch}/{@link
 * TileFluidHatch} expose Forge item/fluid handlers, {@link TileMaintenanceHatch} carries the
 * maintenance flag.
 */
public abstract class TileMultiblockHatchBase extends TileEntity implements IMultiblockPart {

    private BlockPos controllerPos;

    @Nullable
    @Override
    public BlockPos getControllerPos() {
        return controllerPos;
    }

    @Override
    public void setControllerPos(@Nullable BlockPos controllerPos) {
        this.controllerPos = controllerPos;
        markDirty();
    }

    // --- NBT (persist controller link + subclass payload) ---

    /**
     * Forge's default for modded tile entities is {@code oldState != newState}: ANY blockstate change
     * (FORMED/ACTIVE flag, FACING rotation) would destroy this tile and spawn a fresh one, wiping the
     * formed structure, process progress and inventory. Only a different block may replace the tile.
     */
    @Override
    public boolean shouldRefresh(net.minecraft.world.World world, BlockPos pos,
                                 net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }


    @Nonnull
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        if (controllerPos != null) {
            c.setLong("ctrl", controllerPos.toLong());
            c.setBoolean("hasCtrl", true);
        }
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        controllerPos = c.getBoolean("hasCtrl") ? BlockPos.fromLong(c.getLong("ctrl")) : null;
    }

    // --- basic client sync so hatch renders/labels update ---

    protected void syncToClient() {
        if (world != null && !world.isRemote) {
            world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
        }
    }

    @Nonnull
    @Override
    public NBTTagCompound getUpdateTag() {
        return writeToNBT(new NBTTagCompound());
    }

    @Nullable
    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 0, getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        readFromNBT(pkt.getNbtCompound());
    }
}

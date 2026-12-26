package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Small messages from a tile to the clients nearby, through vanilla block events; the tile gets them in {@code receiveClientEvent}. */
public final class TileBlockEvents {
    private TileBlockEvents() {}

    /** Server side. The block has to pass its {@code eventReceived} to {@link #receive}. @param id,param 0..255 */
    public static void send(TileEntity t, int id, int param) { t.getWorld().addBlockEvent(t.getPos(), t.getBlockType(), id, param); }

    /** for {@code Block.eventReceived} */
    public static boolean receive(IBlockState s, World w, BlockPos pos, int id, int param) {
        TileEntity t = w.getTileEntity(pos);
        return t != null && t.receiveClientEvent(id, param);
    }
}

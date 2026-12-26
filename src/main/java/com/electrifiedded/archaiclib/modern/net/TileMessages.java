/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.net;

import com.electrifiedded.archaiclib.v1710.api.network.AbstractPacket;
import com.electrifiedded.archaiclib.v1710.api.network.ArchaicChannel;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.relauncher.Side;

/** From the screen of a tile to the tile on the server, without a packet class for each. Call {@link #install} in preInit. */
public final class TileMessages {
    private TileMessages() {}

    /** Everything in {@code t} was sent by a client: check it. The player is near and may change the block. */
    public interface Receiver { void tileMessage(EntityPlayer p, NBTTagCompound t); }

    private static ArchaicChannel channel;
    public static synchronized void install() { if (channel == null) channel = new ArchaicChannel("archaiclib_tilemsg", Message.class); }

    /** client side */
    public static void send(TileEntity to, NBTTagCompound t) {
        Message m = new Message();
        m.pos = to.getPos();
        m.data = t;
        channel.sendToServer(m);
    }

    public static final class Message extends AbstractPacket {
        BlockPos pos;
        NBTTagCompound data;

        @Override public void writeTo(ByteBuf b, Side s) { b.writeLong(pos.toLong()); ByteBufUtils.writeTag(b, data); }
        @Override public void readFrom(ByteBuf b, Side s) { pos = BlockPos.fromLong(b.readLong()); data = ByteBufUtils.readTag(b); }

        @Override
        public void execute(Side s, EntityPlayer p) {
            if (s != Side.SERVER || p == null || data == null || p.isSpectator() || !p.capabilities.allowEdit) return;
            if (!p.world.isBlockLoaded(pos) || p.getDistanceSqToCenter(pos) > 10 * 10 || !p.world.isBlockModifiable(p, pos)) return;
            TileEntity t = p.world.getTileEntity(pos);
            if (t instanceof Receiver) ((Receiver) t).tileMessage(p, data);
        }
    }
}

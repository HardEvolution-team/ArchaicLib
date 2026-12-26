/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import com.electrifiedded.archaiclib.v1710.api.network.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.relauncher.Side;

/** Messages about moving contraptions. */
public final class ContraptionNet {
    private ContraptionNet() {}
    private static ArchaicChannel channel;

    @SuppressWarnings("unchecked")
    public static synchronized void install() { if (channel == null) channel = new ArchaicChannel("al_contraption", State.class, Change.class, Use.class); }

    static void toTrackers(Entity e, AbstractPacket p) {
        if (!(e.world instanceof WorldServer)) return;
        for (EntityPlayer t : ((WorldServer) e.world).getEntityTracker().getTrackingPlayers(e)) if (t instanceof EntityPlayerMP) channel.sendToPlayer(p, (EntityPlayerMP) t);
    }
    /** tells the clients what is switched off, who sits where */
    public static void sync(EntityContraption e) { toTrackers(e, new State(e)); }
    public static void use(EntityContraption e, EnumHand h, BlockPos local, EnumFacing side) { channel.sendToServer(new Use(e, h, local, side)); }

    private static EntityContraption find(EntityPlayer p, int id) { Entity e = p.world.getEntityByID(id); return e instanceof EntityContraption && ((EntityContraption) e).contraption != null ? (EntityContraption) e : null; }

    /** who sits where, stalled, switched-off parts */
    public static final class State extends AbstractPacket {
        private int id;
        private NBTTagCompound data = new NBTTagCompound();
        public State() {}
        State(EntityContraption e) {
            id = e.getEntityId();
            data.setTag("Riders", e.contraption.writeRiders());
            data.setBoolean("Stalled", e.contraption.stalled);
            net.minecraft.nbt.NBTTagList l = new net.minecraft.nbt.NBTTagList();
            for (net.minecraft.item.ItemStack s : e.contraption.disabled) l.appendTag(s.writeToNBT(new NBTTagCompound()));
            data.setTag("Off", l);
        }
        @Override public void writeTo(ByteBuf b, Side s) { b.writeInt(id); ByteBufUtils.writeTag(b, data); }
        @Override public void readFrom(ByteBuf b, Side s) { id = b.readInt(); data = ByteBufUtils.readTag(b); }
        @Override
        public void execute(Side side, EntityPlayer p) {
            EntityContraption e = side.isClient() && data != null ? find(p, id) : null;
            if (e == null) return;
            e.contraption.readRiders(data.getTagList("Riders", 10));
            e.contraption.stalled = data.getBoolean("Stalled");
            net.minecraft.nbt.NBTTagList l = data.getTagList("Off", 10);
            if (l.tagCount() == 0 && e.contraption.disabled.isEmpty()) return;
            e.contraption.disabled.clear();
            e.contraption.switchParts(net.minecraft.item.ItemStack.EMPTY, true);
            for (int i = 0; i < l.tagCount(); i++) { net.minecraft.item.ItemStack s = new net.minecraft.item.ItemStack(l.getCompoundTagAt(i)); e.contraption.disabled.add(s); e.contraption.switchParts(s, false); }
        }
    }

    public static final class Change extends AbstractPacket {
        private int id, state;
        private long pos;
        public Change() {}
        Change(EntityContraption e, BlockPos p, IBlockState s) { id = e.getEntityId(); pos = p.toLong(); state = Block.getStateId(s); }
        @Override public void writeTo(ByteBuf b, Side s) { b.writeInt(id).writeLong(pos).writeInt(state); }
        @Override public void readFrom(ByteBuf b, Side s) { id = b.readInt(); pos = b.readLong(); state = b.readInt(); }
        @Override public void execute(Side side, EntityPlayer p) { EntityContraption e = side.isClient() ? find(p, id) : null; if (e != null) e.contraption.change(BlockPos.fromLong(pos), Block.getStateById(state)); }
    }

    public static final class Use extends AbstractPacket {
        private int id, hand, side;
        private long pos;
        public Use() {}
        Use(EntityContraption e, EnumHand h, BlockPos p, EnumFacing f) { id = e.getEntityId(); hand = h.ordinal(); pos = p.toLong(); side = f.ordinal(); }
        @Override public void writeTo(ByteBuf b, Side s) { b.writeInt(id).writeByte(hand).writeLong(pos).writeByte(side); }
        @Override public void readFrom(ByteBuf b, Side s) { id = b.readInt(); hand = b.readByte(); pos = b.readLong(); side = b.readByte(); }
        @Override
        public void execute(Side from, EntityPlayer p) {
            EntityContraption e = from.isServer() && !p.isSpectator() ? find(p, id) : null;
            if (e == null) return;
            BlockPos l = BlockPos.fromLong(pos);
            Vec3d v = e.toWorld(new Vec3d(l).add(.5, .5, .5), 1);
            // lag and speed: somewhat more than the reach of a hand
            if (p.getDistanceSq(v.x, v.y, v.z) > 100) return;
            e.use(p, hand == 1 ? EnumHand.OFF_HAND : EnumHand.MAIN_HAND, l, EnumFacing.byIndex(side));
        }
    }
}

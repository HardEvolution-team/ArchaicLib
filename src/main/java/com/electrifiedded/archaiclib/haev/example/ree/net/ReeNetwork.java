package com.electrifiedded.archaiclib.haev.example.ree.net;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import com.electrifiedded.archaiclib.haev.example.ree.ItemWireRouter;
import com.electrifiedded.archaiclib.haev.example.ree.client.ClientWireStore;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The REE network channel. Carries two kinds of message:
 * <ul>
 *   <li>{@link ResetRouterMessage} (server-bound) — the wire router's Ctrl+right-click reset, since
 *       Ctrl only exists on the client;</li>
 *   <li>{@link WireCellMessage} (client-bound) — the full voxel set at one block position, pushed
 *       when a cell's free-wire contents change (or a chunk is first synced), so the client mirror
 *       {@link ClientWireStore} and its renderer stay current. Wire is not a block, so this is how
 *       clients learn about it.</li>
 * </ul>
 * Registered once from the REE bootstrap.
 */
public final class ReeNetwork {

    public static final SimpleNetworkWrapper CHANNEL =
            new SimpleNetworkWrapper(Tags.MOD_ID + ":ree");

    private ReeNetwork() {}

    /** Wire up the channel + handlers. Call once in preInit (safe on both sides). */
    public static void register() {
        CHANNEL.registerMessage(ResetRouterMessage.Handler.class, ResetRouterMessage.class,
                0, net.minecraftforge.fml.relauncher.Side.SERVER);
        CHANNEL.registerMessage(WireCellMessage.Handler.class, WireCellMessage.class,
                1, net.minecraftforge.fml.relauncher.Side.CLIENT);
        CHANNEL.registerMessage(CoreHeatMessage.Handler.class, CoreHeatMessage.class,
                2, net.minecraftforge.fml.relauncher.Side.CLIENT);
        com.electrifiedded.archaiclib.haev.example.ree.part.PartMessages.register(CHANNEL, 3);
    }

    // ------------------------------------------------------------------
    // Client-bound: hot magnetic-core temperatures (for red-hot rendering)
    // ------------------------------------------------------------------

    /** A full snapshot of currently-hot core voxels: cell keys + °C. Empty = nothing is hot. */
    public static final class CoreHeatMessage implements IMessage {
        private long[] keys;
        private short[] temps;

        public CoreHeatMessage() {}

        public CoreHeatMessage(long[] keys, int[] tempsC) {
            this.keys = keys;
            this.temps = new short[tempsC.length];
            for (int i = 0; i < tempsC.length; i++) this.temps[i] = (short) tempsC[i];
        }

        @Override public void fromBytes(ByteBuf buf) {
            int n = buf.readUnsignedShort();
            keys = new long[n];
            temps = new short[n];
            for (int i = 0; i < n; i++) {
                keys[i] = buf.readLong();
                temps[i] = buf.readShort();
            }
        }

        @Override public void toBytes(ByteBuf buf) {
            buf.writeShort(keys.length);
            for (int i = 0; i < keys.length; i++) {
                buf.writeLong(keys[i]);
                buf.writeShort(temps[i]);
            }
        }

        public static final class Handler implements IMessageHandler<CoreHeatMessage, IMessage> {
            @Override
            public IMessage onMessage(CoreHeatMessage msg, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() -> {
                    long nowTick = net.minecraft.client.Minecraft.getMinecraft().world == null
                            ? 0 : net.minecraft.client.Minecraft.getMinecraft().world.getTotalWorldTime();
                    com.electrifiedded.archaiclib.haev.example.ree.client.ClientCoreHeat.replaceAll(
                            msg.keys, unpack(msg.temps), nowTick);
                });
                return null;
            }
        }

        private static int[] unpack(short[] temps) {
            int[] out = new int[temps.length];
            for (int i = 0; i < temps.length; i++) out[i] = temps[i] & 0xFFFF;
            return out;
        }
    }

    // ------------------------------------------------------------------
    // Client-bound: free-wire voxels at one cell
    // ------------------------------------------------------------------

    /** The full voxel set at one block position (empty set = cell cleared). */
    public static final class WireCellMessage implements IMessage {
        private long pos;
        private short[] packed;
        private byte[] contacts;

        public WireCellMessage() {}

        public WireCellMessage(BlockPos pos, Set<WireVoxel> voxels) {
            this.pos = pos.toLong();
            this.packed = new short[voxels.size()];
            this.contacts = new byte[voxels.size()];
            int i = 0;
            for (WireVoxel v : voxels) {
                packed[i] = v.packed();
                contacts[i] = (byte) v.storedContacts();
                i++;
            }
        }

        @Override public void fromBytes(ByteBuf buf) {
            pos = buf.readLong();
            int n = buf.readUnsignedShort();
            packed = new short[n];
            contacts = new byte[n];
            for (int i = 0; i < n; i++) {
                packed[i] = buf.readShort();
                contacts[i] = buf.readByte();
            }
        }

        @Override public void toBytes(ByteBuf buf) {
            buf.writeLong(pos);
            buf.writeShort(packed.length);
            for (int i = 0; i < packed.length; i++) {
                buf.writeShort(packed[i]);
                buf.writeByte(contacts[i]);
            }
        }

        public static final class Handler implements IMessageHandler<WireCellMessage, IMessage> {
            @Override
            public IMessage onMessage(WireCellMessage msg, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() -> {
                    Set<WireVoxel> voxels = new LinkedHashSet<>();
                    for (int i = 0; i < msg.packed.length; i++) {
                        voxels.add(WireVoxel.fromPacked(msg.packed[i], msg.contacts[i] & 0xFF));
                    }
                    ClientWireStore.set(BlockPos.fromLong(msg.pos), voxels);
                });
                return null;
            }
        }
    }

    // ------------------------------------------------------------------
    // Server-bound: router reset
    // ------------------------------------------------------------------

    /** Empty request: "clear my router's point A". The held item identifies which router. */
    public static final class ResetRouterMessage implements IMessage {
        public ResetRouterMessage() {}

        @Override public void fromBytes(ByteBuf buf) { /* no payload */ }
        @Override public void toBytes(ByteBuf buf)   { /* no payload */ }

        public static final class Handler implements IMessageHandler<ResetRouterMessage, IMessage> {
            @Override
            public IMessage onMessage(ResetRouterMessage msg, MessageContext ctx) {
                EntityPlayerMP player = ctx.getServerHandler().player;
                player.getServerWorld().addScheduledTask(() -> {
                    ItemStack main = player.getHeldItemMainhand();
                    ItemStack off = player.getHeldItemOffhand();
                    if (main.getItem() instanceof ItemWireRouter) ItemWireRouter.resetPoint(main);
                    else if (off.getItem() instanceof ItemWireRouter) ItemWireRouter.resetPoint(off);
                    player.sendStatusMessage(
                            new net.minecraft.util.text.TextComponentString("[Router] Route point cleared"), true);
                });
                return null;
            }
        }
    }
}

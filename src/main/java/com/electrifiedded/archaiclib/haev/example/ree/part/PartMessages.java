package com.electrifiedded.archaiclib.haev.example.ree.part;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/**
 * Packets for pixel parts. Parts are world data, not blocks or entities, so clients learn about them
 * only through these:
 * <ul>
 *   <li>{@link Snapshot} — every part in the player's dimension (login, dimension change);</li>
 *   <li>{@link Upsert} / {@link Remove} — one part placed/changed/removed;</li>
 *   <li>{@link Visuals} — batched temperature + glow (LED brightness, heat tint);</li>
 *   <li>{@link Action} (server-bound) — the player used/broke the part under their crosshair.</li>
 * </ul>
 */
public final class PartMessages {

    private PartMessages() {}

    public static void register(SimpleNetworkWrapper ch, int firstId) {
        ch.registerMessage(Snapshot.Handler.class, Snapshot.class, firstId, Side.CLIENT);
        ch.registerMessage(Upsert.Handler.class, Upsert.class, firstId + 1, Side.CLIENT);
        ch.registerMessage(Remove.Handler.class, Remove.class, firstId + 2, Side.CLIENT);
        ch.registerMessage(Visuals.Handler.class, Visuals.class, firstId + 3, Side.CLIENT);
        ch.registerMessage(Action.Handler.class, Action.class, firstId + 4, Side.SERVER);
        ch.registerMessage(Definitions.Handler.class, Definitions.class, firstId + 5, Side.CLIENT);
    }

    /** The server's JSON schematic sources (id → JSON text), sent before any part snapshot. */
    public static final class Definitions implements IMessage {
        java.util.Map<String, String> sources;

        public Definitions() {}

        public Definitions(java.util.Map<String, String> sources) { this.sources = sources; }

        @Override
        public void fromBytes(ByteBuf buf) {
            int n = buf.readInt();
            sources = new java.util.LinkedHashMap<>();
            for (int i = 0; i < n; i++) {
                String id = ByteBufUtils.readUTF8String(buf);
                byte[] text = new byte[buf.readInt()];
                buf.readBytes(text);
                sources.put(id, new String(text, java.nio.charset.StandardCharsets.UTF_8));
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(sources.size());
            for (java.util.Map.Entry<String, String> e : sources.entrySet()) {
                ByteBufUtils.writeUTF8String(buf, e.getKey());
                byte[] text = e.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                buf.writeInt(text.length);
                buf.writeBytes(text);
            }
        }

        public static final class Handler implements IMessageHandler<Definitions, IMessage> {
            @Override
            public IMessage onMessage(Definitions msg, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() ->
                        SchematicLoader.acceptFromServer(msg.sources));
                return null;
            }
        }
    }

    // ------------------------------------------------------------------

    public static final class Snapshot implements IMessage {
        NBTTagCompound tag;

        public Snapshot() {}

        public Snapshot(NBTTagCompound tag) { this.tag = tag; }

        @Override public void fromBytes(ByteBuf buf) { tag = ByteBufUtils.readTag(buf); }
        @Override public void toBytes(ByteBuf buf) { ByteBufUtils.writeTag(buf, tag); }

        public static final class Handler implements IMessageHandler<Snapshot, IMessage> {
            @Override
            public IMessage onMessage(Snapshot msg, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() ->
                        com.electrifiedded.archaiclib.haev.example.ree.part.client.ClientPartStore.replaceAll(msg.tag));
                return null;
            }
        }
    }

    public static final class Upsert implements IMessage {
        NBTTagCompound tag;

        public Upsert() {}

        public Upsert(NBTTagCompound tag) { this.tag = tag; }

        @Override public void fromBytes(ByteBuf buf) { tag = ByteBufUtils.readTag(buf); }
        @Override public void toBytes(ByteBuf buf) { ByteBufUtils.writeTag(buf, tag); }

        public static final class Handler implements IMessageHandler<Upsert, IMessage> {
            @Override
            public IMessage onMessage(Upsert msg, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() ->
                        com.electrifiedded.archaiclib.haev.example.ree.part.client.ClientPartStore.upsert(msg.tag));
                return null;
            }
        }
    }

    public static final class Remove implements IMessage {
        int id;

        public Remove() {}

        public Remove(int id) { this.id = id; }

        @Override public void fromBytes(ByteBuf buf) { id = buf.readInt(); }
        @Override public void toBytes(ByteBuf buf) { buf.writeInt(id); }

        public static final class Handler implements IMessageHandler<Remove, IMessage> {
            @Override
            public IMessage onMessage(Remove msg, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() ->
                        com.electrifiedded.archaiclib.haev.example.ree.part.client.ClientPartStore.remove(msg.id));
                return null;
            }
        }
    }

    public static final class Visuals implements IMessage {
        static final int CH = com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual.GLOW_CHANNELS;
        int[] ids;
        float[] temps;
        /** {@code CH} brightness channels per part, flattened. */
        float[] glows;

        public Visuals() {}

        public Visuals(int[] ids, float[] temps, float[] glows) {
            this.ids = ids;
            this.temps = temps;
            this.glows = glows;
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            int n = buf.readInt();
            ids = new int[n];
            temps = new float[n];
            glows = new float[n * CH];
            for (int i = 0; i < n; i++) {
                ids[i] = buf.readInt();
                temps[i] = buf.readFloat();
                for (int c = 0; c < CH; c++) glows[i * CH + c] = buf.readFloat();
            }
        }

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeInt(ids.length);
            for (int i = 0; i < ids.length; i++) {
                buf.writeInt(ids[i]);
                buf.writeFloat(temps[i]);
                for (int c = 0; c < CH; c++) buf.writeFloat(glows[i * CH + c]);
            }
        }

        public static final class Handler implements IMessageHandler<Visuals, IMessage> {
            @Override
            public IMessage onMessage(Visuals msg, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() ->
                        com.electrifiedded.archaiclib.haev.example.ree.part.client.ClientPartStore.visuals(msg.ids, msg.temps, msg.glows));
                return null;
            }
        }
    }

    /** Server-bound: the player acted on part {@code id}. */
    public static final class Action implements IMessage {
        public static final byte USE = 0, BREAK = 1;

        int id;
        byte action;

        public Action() {}

        public Action(int id, byte action) {
            this.id = id;
            this.action = action;
        }

        @Override public void fromBytes(ByteBuf buf) { id = buf.readInt(); action = buf.readByte(); }
        @Override public void toBytes(ByteBuf buf) { buf.writeInt(id); buf.writeByte(action); }

        public static final class Handler implements IMessageHandler<Action, IMessage> {
            @Override
            public IMessage onMessage(Action msg, MessageContext ctx) {
                EntityPlayerMP player = ctx.getServerHandler().player;
                player.getServerWorld().addScheduledTask(() -> PartInteraction.handle(player, msg.id, msg.action));
                return null;
            }
        }
    }
}

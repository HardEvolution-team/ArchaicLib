package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.api.climate.ConfigSnapshot;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The climate channel. The channel itself is always registered (both sides must agree on it during
 * the handshake), but nothing is ever sent while the system is disabled — a client that receives no
 * {@link ConfigMessage} treats the server as climate-off.
 */
public final class ClimateNetwork {

    public static final SimpleNetworkWrapper CHANNEL = new SimpleNetworkWrapper(Tags.MOD_ID + ":climate");

    private static boolean registered;

    private ClimateNetwork() {}

    public static void register() {
        if (registered) return;
        registered = true;
        CHANNEL.registerMessage(ConfigMessage.Handler.class, ConfigMessage.class, 0, Side.CLIENT);
        CHANNEL.registerMessage(BodyMessage.Handler.class, BodyMessage.class, 1, Side.CLIENT);
    }

    /** Push the player's own body state (once per body update). */
    public static void sendBody(EntityPlayerMP player, BodyHandler.Entry e) {
        int sens = com.electrifiedded.archaiclib.haev.api.climate.BodyModel.sensation(e.state, e.flows, ClimateConfig.body);
        CHANNEL.sendTo(new BodyMessage((float) e.state.coreC, (float) e.state.skinC, (float) e.state.wetness,
                (float) e.airC, (float) e.feltC, (byte) sens, (byte) e.stage.ordinal(),
                ClimateService.INSTANCE.sample(player.world, player.getPosition()).inRoom()), player);
    }

    /** Client-bound: the player's body numbers for the HUD. */
    public static final class BodyMessage implements IMessage {
        public float core, skin, wet, air, felt;
        public byte sensation, stage;
        public boolean inRoom;

        public BodyMessage() {}

        public BodyMessage(float core, float skin, float wet, float air, float felt, byte sensation, byte stage,
                           boolean inRoom) {
            this.core = core; this.skin = skin; this.wet = wet; this.air = air; this.felt = felt;
            this.sensation = sensation; this.stage = stage; this.inRoom = inRoom;
        }

        @Override public void fromBytes(ByteBuf b) {
            core = b.readFloat(); skin = b.readFloat(); wet = b.readFloat(); air = b.readFloat(); felt = b.readFloat();
            sensation = b.readByte(); stage = b.readByte(); inRoom = b.readBoolean();
        }

        @Override public void toBytes(ByteBuf b) {
            b.writeFloat(core); b.writeFloat(skin); b.writeFloat(wet); b.writeFloat(air); b.writeFloat(felt);
            b.writeByte(sensation); b.writeByte(stage); b.writeBoolean(inRoom);
        }

        public static final class Handler implements IMessageHandler<BodyMessage, IMessage> {
            @Override
            public IMessage onMessage(BodyMessage msg, MessageContext ctx) {
                com.electrifiedded.archaiclib.haev.climate.client.ClimateClient.receiveBody(msg);
                return null;
            }
        }
    }

    /** Push the server's authoritative config to one player. */
    public static void sendConfig(EntityPlayerMP player) {
        CHANNEL.sendTo(new ConfigMessage(ConfigSnapshot.capture(ClimateConfig.class)), player);
    }

    /** Push the server's config to everyone (after a live config change). */
    public static void sendConfigToAll() {
        CHANNEL.sendToAll(new ConfigMessage(ConfigSnapshot.capture(ClimateConfig.class)));
    }

    /** Client-bound: the full server climate config as flat key/value pairs. */
    public static final class ConfigMessage implements IMessage {
        private Map<String, String> values;

        public ConfigMessage() {}

        public ConfigMessage(Map<String, String> values) { this.values = values; }

        public Map<String, String> values() { return values; }

        @Override public void fromBytes(ByteBuf buf) {
            int n = buf.readUnsignedShort();
            values = new LinkedHashMap<>(n * 2);
            for (int i = 0; i < n; i++) {
                String k = ByteBufUtils.readUTF8String(buf);
                values.put(k, ByteBufUtils.readUTF8String(buf));
            }
        }

        @Override public void toBytes(ByteBuf buf) {
            buf.writeShort(values.size());
            for (Map.Entry<String, String> e : values.entrySet()) {
                ByteBufUtils.writeUTF8String(buf, e.getKey());
                ByteBufUtils.writeUTF8String(buf, e.getValue());
            }
        }

        public static final class Handler implements IMessageHandler<ConfigMessage, IMessage> {
            @Override
            public IMessage onMessage(ConfigMessage msg, MessageContext ctx) {
                com.electrifiedded.archaiclib.haev.climate.client.ClimateClient.receiveConfig(msg.values());
                return null;
            }
        }
    }
}

package com.electrifiedded.archaiclib.haev.example.ree.net;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.arc.Discharges;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.example.ree.ItemSpanSpool;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Network of the electrical visuals: free-angle span geometry (full list per dimension), hot span /
 * voxel temperatures, every solve's discharges (burning channels, sparks, corona, ended arcs) and
 * one-shot effects (smoke, steam, flame, molten metal). Everything is drawn client-side by shaders.
 * Also carries the span spool's client-aimed actions to the server.
 */
public final class ReeFxNetwork {

    public static final SimpleNetworkWrapper CHANNEL = new SimpleNetworkWrapper(Tags.MOD_ID + ":reefx");
    public static final ReeFxNetwork EVENTS = new ReeFxNetwork();
    private static final double FX_RANGE = 160;

    public static final int FX_SMOKE = 0, FX_STEAM = 1, FX_FLAME = 2, FX_SOOT = 3, FX_MOLTEN = 4, FX_FIZZ = 5,
            FX_FLASH = 6, FX_GLOW = 7;

    private ReeFxNetwork() {}

    public static void register() {
        CHANNEL.registerMessage(SpanListMessage.Handler.class, SpanListMessage.class, 0, Side.CLIENT);
        CHANNEL.registerMessage(DischargeMessage.Handler.class, DischargeMessage.class, 1, Side.CLIENT);
        CHANNEL.registerMessage(HeatMessage.Handler.class, HeatMessage.class, 2, Side.CLIENT);
        CHANNEL.registerMessage(FxMessage.Handler.class, FxMessage.class, 3, Side.CLIENT);
        CHANNEL.registerMessage(SpoolActionMessage.Handler.class, SpoolActionMessage.class, 4, Side.SERVER);
        ReeWireManager.INSTANCE.setSpanSyncSink(ReeFxNetwork::sendSpansToDim);
    }

    // ------------------------------------------------------------------ server → client

    public static void sendSpans(EntityPlayerMP p) {
        CHANNEL.sendTo(new SpanListMessage(ReeWireManager.INSTANCE.spans(p.world).all()), p);
    }

    public static void sendSpansToDim(World world) {
        if (world.isRemote) return;
        CHANNEL.sendToDimension(new SpanListMessage(ReeWireManager.INSTANCE.spans(world).all()),
                world.provider.getDimension());
    }

    public static void sendDischarges(WorldServer ws, Discharges.Result r) {
        if (r.arcs().isEmpty() && r.ended().isEmpty() && r.corona().isEmpty() && r.sparks().isEmpty()) return;
        DischargeMessage m = new DischargeMessage();
        for (Discharges.Arc a : r.arcs()) {
            if (a.kind == Discharges.Kind.STRIKE) continue; // drawn as its spark until it proves sustained
            m.arcs.add(new ArcData(a.id, (byte) a.kind.ordinal(), (short) a.generation, (float) a.amps,
                    (float) a.volts, (float) a.powerW(), a.toEarth, floats(a.path), (float) a.rateHz, (float) a.pulseJ,
                    (float) a.peakAmps, (float) a.polarity, (float) a.driveHz));
        }
        for (Discharges.Spark s : r.sparks()) {
            m.sparks.add(new SparkData(s.arcId(), (float) s.volts(), s.toEarth(), floats(s.path())));
        }
        for (Discharges.Corona c : r.corona()) m.corona.add(new float[]{(float) c.x(), (float) c.y(), (float) c.z(), (float) c.strength()});
        for (Discharges.Arc a : r.ended()) m.ended.add(a.id);
        double x, y, z;
        if (!r.arcs().isEmpty()) { double[] p = r.arcs().get(0).path[0]; x = p[0]; y = p[1]; z = p[2]; }
        else if (!r.sparks().isEmpty()) { double[] p = r.sparks().get(0).path()[0]; x = p[0]; y = p[1]; z = p[2]; }
        else if (!r.corona().isEmpty()) { Discharges.Corona c = r.corona().get(0); x = c.x(); y = c.y(); z = c.z(); }
        else { double[] p = r.ended().get(0).path[0]; x = p[0]; y = p[1]; z = p[2]; }
        CHANNEL.sendToAllAround(m, new NetworkRegistry.TargetPoint(ws.provider.getDimension(), x, y, z, FX_RANGE));
    }

    private static float[] floats(double[][] pts) {
        float[] f = new float[pts.length * 3];
        for (int i = 0; i < pts.length; i++) { f[i * 3] = (float) pts[i][0]; f[i * 3 + 1] = (float) pts[i][1]; f[i * 3 + 2] = (float) pts[i][2]; }
        return f;
    }

    public static void sendSpanHeat(WorldServer ws, List<WireSpan> spans, List<Double> temps) {
        HeatMessage m = new HeatMessage();
        m.spans = true;
        m.keys = new long[spans.size()];
        m.temps = new float[spans.size()];
        for (int i = 0; i < spans.size(); i++) { m.keys[i] = spans.get(i).id(); m.temps[i] = temps.get(i).floatValue(); }
        double[] c = spans.get(0).pointAt(0.5);
        CHANNEL.sendToAllAround(m, new NetworkRegistry.TargetPoint(ws.provider.getDimension(), c[0], c[1], c[2], FX_RANGE));
    }

    /** Hot voxel wire cells (cell key → °C). */
    public static void sendWireHeat(WorldServer ws, long[] keys, float[] temps, double x, double y, double z) {
        if (keys.length == 0) return;
        HeatMessage m = new HeatMessage();
        m.spans = false;
        m.keys = keys;
        m.temps = temps;
        CHANNEL.sendToAllAround(m, new NetworkRegistry.TargetPoint(ws.provider.getDimension(), x, y, z, FX_RANGE));
    }

    public static void sendFx(WorldServer ws, int type, double x, double y, double z, float intensity, float seconds) {
        sendFx(ws, type, x, y, z, intensity, seconds, 0);
    }

    public static void sendFx(WorldServer ws, int type, double x, double y, double z, float intensity, float seconds, int color) {
        FxMessage m = new FxMessage();
        m.type = (byte) type;
        m.x = (float) x; m.y = (float) y; m.z = (float) z;
        m.intensity = intensity;
        m.seconds = seconds;
        m.color = color;
        CHANNEL.sendToAllAround(m, new NetworkRegistry.TargetPoint(ws.provider.getDimension(), x, y, z, FX_RANGE));
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) { send(e.player); }

    @SubscribeEvent
    public void onDim(PlayerEvent.PlayerChangedDimensionEvent e) { send(e.player); }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent e) { send(e.player); }

    private static void send(EntityPlayer p) {
        if (p instanceof EntityPlayerMP mp) sendSpans(mp);
    }

    // ------------------------------------------------------------------ messages

    public static final class SpanListMessage implements IMessage {
        public List<WireSpan> spans = new ArrayList<>();

        public SpanListMessage() {}

        public SpanListMessage(Collection<WireSpan> spans) { this.spans = new ArrayList<>(spans); }

        @Override public void fromBytes(ByteBuf b) {
            int n = b.readInt();
            spans = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int id = b.readInt();
                long ka = b.readLong(), kb = b.readLong();
                double ax = b.readDouble(), ay = b.readDouble(), az = b.readDouble();
                double bx = b.readDouble(), by = b.readDouble(), bz = b.readDouble();
                spans.add(new WireSpan(id, ka, kb, ax, ay, az, bx, by, bz, b.readByte(), b.readBoolean(), b.readFloat()));
            }
        }

        @Override public void toBytes(ByteBuf b) {
            b.writeInt(spans.size());
            for (WireSpan s : spans) {
                b.writeInt(s.id()); b.writeLong(s.keyA()); b.writeLong(s.keyB());
                b.writeDouble(s.ax()); b.writeDouble(s.ay()); b.writeDouble(s.az());
                b.writeDouble(s.bx()); b.writeDouble(s.by()); b.writeDouble(s.bz());
                b.writeByte(s.material()); b.writeBoolean(s.bare()); b.writeFloat((float) s.sagM());
            }
        }

        public static final class Handler implements IMessageHandler<SpanListMessage, IMessage> {
            @Override public IMessage onMessage(SpanListMessage m, MessageContext ctx) {
                com.electrifiedded.archaiclib.haev.example.ree.client.ClientReeFx.receiveSpans(m.spans);
                return null;
            }
        }
    }

    /** A discharge channel: kind = {@link Discharges.Kind} ordinal; spark-train rate/energy, polarity, drive Hz. */
    public record ArcData(int id, byte kind, short generation, float amps, float volts, float watts, boolean toEarth,
                          float[] pts, float rateHz, float pulseJ, float peakAmps, float polarity, float driveHz) {}

    public record SparkData(int arcId, float volts, boolean toEarth, float[] pts) {}

    public static final class DischargeMessage implements IMessage {
        public List<ArcData> arcs = new ArrayList<>();
        public List<SparkData> sparks = new ArrayList<>();
        public List<float[]> corona = new ArrayList<>();
        public List<Integer> ended = new ArrayList<>();

        private static float[] readPts(ByteBuf b) {
            int n = b.readUnsignedByte();
            float[] f = new float[n * 3];
            for (int i = 0; i < f.length; i++) f[i] = b.readFloat();
            return f;
        }

        private static void writePts(ByteBuf b, float[] f) {
            b.writeByte(f.length / 3);
            for (float v : f) b.writeFloat(v);
        }

        @Override public void fromBytes(ByteBuf b) {
            int n = b.readUnsignedShort();
            for (int i = 0; i < n; i++) {
                arcs.add(new ArcData(b.readInt(), b.readByte(), b.readShort(), b.readFloat(), b.readFloat(), b.readFloat(),
                        b.readBoolean(), readPts(b), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat()));
            }
            n = b.readUnsignedShort();
            for (int i = 0; i < n; i++) sparks.add(new SparkData(b.readInt(), b.readFloat(), b.readBoolean(), readPts(b)));
            n = b.readUnsignedShort();
            for (int i = 0; i < n; i++) corona.add(new float[]{b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat()});
            n = b.readUnsignedShort();
            for (int i = 0; i < n; i++) ended.add(b.readInt());
        }

        @Override public void toBytes(ByteBuf b) {
            b.writeShort(arcs.size());
            for (ArcData a : arcs) {
                b.writeInt(a.id()); b.writeByte(a.kind()); b.writeShort(a.generation()); b.writeFloat(a.amps());
                b.writeFloat(a.volts()); b.writeFloat(a.watts()); b.writeBoolean(a.toEarth()); writePts(b, a.pts());
                b.writeFloat(a.rateHz()); b.writeFloat(a.pulseJ()); b.writeFloat(a.peakAmps()); b.writeFloat(a.polarity());
                b.writeFloat(a.driveHz());
            }
            b.writeShort(sparks.size());
            for (SparkData s : sparks) { b.writeInt(s.arcId()); b.writeFloat(s.volts()); b.writeBoolean(s.toEarth()); writePts(b, s.pts()); }
            b.writeShort(corona.size());
            for (float[] f : corona) for (float v : f) b.writeFloat(v);
            b.writeShort(ended.size());
            for (int id : ended) b.writeInt(id);
        }

        public static final class Handler implements IMessageHandler<DischargeMessage, IMessage> {
            @Override public IMessage onMessage(DischargeMessage m, MessageContext ctx) {
                com.electrifiedded.archaiclib.haev.example.ree.client.ClientReeFx.receiveDischarges(m);
                return null;
            }
        }
    }

    /** Temperatures of hot spans (keys = span ids) or voxel wire cells (keys = cell keys). */
    public static final class HeatMessage implements IMessage {
        public boolean spans;
        public long[] keys = new long[0];
        public float[] temps = new float[0];

        @Override public void fromBytes(ByteBuf b) {
            spans = b.readBoolean();
            int n = b.readUnsignedShort();
            keys = new long[n]; temps = new float[n];
            for (int i = 0; i < n; i++) { keys[i] = b.readLong(); temps[i] = b.readFloat(); }
        }

        @Override public void toBytes(ByteBuf b) {
            b.writeBoolean(spans);
            int n = Math.min(keys.length, 65535);
            b.writeShort(n);
            for (int i = 0; i < n; i++) { b.writeLong(keys[i]); b.writeFloat(temps[i]); }
        }

        public static final class Handler implements IMessageHandler<HeatMessage, IMessage> {
            @Override public IMessage onMessage(HeatMessage m, MessageContext ctx) {
                com.electrifiedded.archaiclib.haev.example.ree.client.ClientReeFx.receiveHeat(m.spans, m.keys, m.temps);
                return null;
            }
        }
    }

    public static final class FxMessage implements IMessage {
        public byte type;
        public float x, y, z, intensity, seconds;
        public int color;

        @Override public void fromBytes(ByteBuf b) {
            type = b.readByte(); x = b.readFloat(); y = b.readFloat(); z = b.readFloat();
            intensity = b.readFloat(); seconds = b.readFloat(); color = b.readInt();
        }

        @Override public void toBytes(ByteBuf b) {
            b.writeByte(type); b.writeFloat(x); b.writeFloat(y); b.writeFloat(z);
            b.writeFloat(intensity); b.writeFloat(seconds); b.writeInt(color);
        }

        public static final class Handler implements IMessageHandler<FxMessage, IMessage> {
            @Override public IMessage onMessage(FxMessage m, MessageContext ctx) {
                com.electrifiedded.archaiclib.haev.example.ree.client.ClientReeFx.receiveFx(m.type, m.x, m.y, m.z, m.intensity, m.seconds, m.color);
                return null;
            }
        }
    }

    // ------------------------------------------------------------------ client → server (span spool)

    /** What the span spool's holder aimed at: action, exact point, and an optional existing node/span. */
    public static final class SpoolActionMessage implements IMessage {
        public static final byte PLACE = 0, REMOVE = 1, FINISH = 2, BRANCH = 3;
        public byte action;
        public double x, y, z;
        /** Existing node key to attach to (Long.MIN_VALUE: none). */
        public long node = Long.MIN_VALUE;
        /** Existing span to split at {@link #t} (or remove), −1 none. */
        public int span = -1;
        public float t;

        public SpoolActionMessage() {}

        @Override public void fromBytes(ByteBuf b) {
            action = b.readByte(); x = b.readDouble(); y = b.readDouble(); z = b.readDouble();
            node = b.readLong(); span = b.readInt(); t = b.readFloat();
        }

        @Override public void toBytes(ByteBuf b) {
            b.writeByte(action); b.writeDouble(x); b.writeDouble(y); b.writeDouble(z);
            b.writeLong(node); b.writeInt(span); b.writeFloat(t);
        }

        public static final class Handler implements IMessageHandler<SpoolActionMessage, IMessage> {
            @Override public IMessage onMessage(SpoolActionMessage m, MessageContext ctx) {
                EntityPlayerMP p = ctx.getServerHandler().player;
                p.getServerWorld().addScheduledTask(() -> ItemSpanSpool.handleAction(p, m));
                return null;
            }
        }
    }
}

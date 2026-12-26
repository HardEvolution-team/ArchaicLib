package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.api.ree.wire.SpanStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Client mirror of the electrical visuals. Server solves arrive every 0.2 s; burning channels are
 * interpolated between consecutive solves (they rise and writhe smoothly), sparks live for a few
 * frames, and everything else (hot wires, smoke, steam, molten metal) has its own short simulation.
 * All times are real seconds ({@link #now()}).
 */
@SideOnly(Side.CLIENT)
public final class ClientReeFx {

    public static final SpanStore SPANS = new SpanStore();

    /** Duration of one server window, s. */
    public static final double WINDOW = 0.2;

    /** A burning channel: previous and current solved polylines, blended over one window. */
    public static final class ArcView {
        public final int id;
        public int kind, generation;
        public float amps, volts, watts;
        /** Spark train: pulses per second and joules per pulse; polarity ±1 DC / 0 AC; drive Hz. */
        public float rateHz, pulseJ, peakAmps, polarity, driveHz;
        public boolean toEarth;
        double nextPulse = -1;
        public float[] prev, cur;
        public double received, lastSeen, dying = -1;
        public final long seed;

        ArcView(int id) { this.id = id; this.seed = id * 7919L; }

        /** Interpolated polyline at time t. */
        public float[] at(double t) {
            if (prev == null || prev.length != cur.length) return cur;
            float k = (float) Math.max(0, Math.min(1, (t - received) / WINDOW));
            k = k * k * (3 - 2 * k);
            float[] o = new float[cur.length];
            for (int i = 0; i < o.length; i++) o[i] = prev[i] + (cur[i] - prev[i]) * k;
            return o;
        }

        /** 1 while burning, fading to 0 over 0.12 s once ended. */
        public float alive(double t) { return dying < 0 ? 1f : (float) Math.max(0, 1 - (t - dying) / 0.12); }
    }

    /**
     * A breakdown streamer: lives a few frames, may re-flash along a slightly different path.
     * {@code energyJ} is the energy the pulse dumped (brightness, flash, loudness).
     */
    public record SparkView(float[] pts, float volts, boolean toEarth, double born, long seed, int flashes, float energyJ,
                            float persist) {}

    /** A sound waiting for its travel time (light arrives first, the crack a moment later). */
    private record Delayed(double at, net.minecraft.util.SoundEvent sound, float x, float y, float z, float volume, float pitch) {}

    private static final List<Delayed> SOUNDS = new ArrayList<>();
    /** Speed of sound in air, m/s. */
    private static final double SOUND_SPEED = 343;
    /** Visual cap on a spark train's rate: faster trains still dump their energy, just in fewer bolts. */
    private static final double MAX_VISUAL_RATE = 45;

    /** A shader smoke/steam/flame plume or flash at a point. */
    public static final class Plume {
        public final int type;
        public final double x, y, z;
        public final float intensity, duration;
        public final double born;
        public final long seed;
        public final int color;

        Plume(int type, double x, double y, double z, float intensity, float duration, double born, long seed, int color) {
            this.type = type; this.x = x; this.y = y; this.z = z; this.intensity = intensity;
            this.duration = duration; this.born = born; this.seed = seed; this.color = color;
        }

        public float age(double t) { return (float) ((t - born) / duration); }
    }

    /** A falling glowing droplet of molten metal (simulated here, drawn by the glow shader). */
    public static final class Drop {
        public double x, y, z, vx, vy, vz;
        public double tempC;
        public final double born;
        public boolean landed;
        public final int color;

        Drop(double x, double y, double z, double vx, double vy, double vz, double tempC, double born, int color) {
            this.x = x; this.y = y; this.z = z; this.vx = vx; this.vy = vy; this.vz = vz;
            this.tempC = tempC; this.born = born; this.color = color;
        }
    }

    public static final Map<Integer, ArcView> ARCS = new HashMap<>();
    public static final List<SparkView> SPARKS = new ArrayList<>();
    /** x, y, z, strength. */
    public static final List<float[]> CORONA = new ArrayList<>();
    public static double coronaUntil;
    /** span id → {tempC, until} */
    public static final Map<Integer, double[]> SPAN_HEAT = new HashMap<>();
    /** voxel cell key → {tempC, until} */
    public static final Map<Long, double[]> WIRE_HEAT = new HashMap<>();
    public static final List<Plume> PLUMES = new ArrayList<>();
    public static final List<Drop> DROPS = new ArrayList<>();

    private static final long T0 = System.nanoTime();
    private static final Random RND = new Random();
    private static double lastSim = -1;

    private ClientReeFx() {}

    public static double now() { return (System.nanoTime() - T0) * 1e-9; }

    public static void receiveSpans(List<WireSpan> spans) {
        Minecraft.getMinecraft().addScheduledTask(() -> SPANS.replaceAll(spans));
    }

    public static void receiveDischarges(ReeFxNetwork.DischargeMessage m) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            double t = now();
            for (ReeFxNetwork.ArcData a : m.arcs) {
                ArcView v = ARCS.get(a.id());
                boolean jump = v == null || v.generation != a.generation() || v.dying >= 0;
                if (v == null) { v = new ArcView(a.id()); ARCS.put(a.id(), v); }
                if (jump || v.cur == null) {
                    v.prev = a.pts();
                } else {
                    v.prev = v.at(t);
                }
                v.cur = a.pts();
                v.kind = a.kind();
                v.generation = a.generation();
                v.amps = a.amps();
                v.volts = a.volts();
                v.watts = a.watts();
                v.toEarth = a.toEarth();
                v.rateHz = a.rateHz();
                v.pulseJ = a.pulseJ();
                v.peakAmps = a.peakAmps();
                v.polarity = a.polarity();
                v.driveHz = a.driveHz();
                v.received = t;
                v.lastSeen = t;
                v.dying = -1;
            }
            for (ReeFxNetwork.SparkData s : m.sparks) {
                int flashes = 1 + RND.nextInt(s.volts() > 5e4 ? 3 : 2);
                // The breakdown itself: the stray capacitance of the electrodes (~50 pF) dumps.
                float e = (float) (0.5 * 50e-12 * s.volts() * s.volts());
                spark(s.pts(), s.volts(), s.toEarth(), t, flashes, e);
            }
            for (int id : m.ended) {
                ArcView v = ARCS.get(id);
                if (v != null && v.dying < 0) v.dying = t;
            }
            if (!m.corona.isEmpty()) {
                CORONA.clear();
                CORONA.addAll(m.corona);
                coronaUntil = t + 0.35;
            }
        });
    }

    /** Add a spark bolt and schedule its crack, delayed by the distance to the listener. */
    static void spark(float[] pts, float volts, boolean toEarth, double t, int flashes, float energyJ) {
        spark(pts, volts, toEarth, t, flashes, energyJ, 1f);
    }

    /** {@code persist} scales how long the bolt stays on screen (a spark-train pulse is a flicker). */
    static void spark(float[] pts, float volts, boolean toEarth, double t, int flashes, float energyJ, float persist) {
        if (SPARKS.size() > 200) SPARKS.remove(0);
        SPARKS.add(new SparkView(pts, volts, toEarth, t, RND.nextLong(), flashes, energyJ, persist));
        int m = pts.length / 6;
        float x = pts[m * 3], y = pts[m * 3 + 1], z = pts[m * 3 + 2];
        double dist = 0;
        net.minecraft.entity.Entity view = Minecraft.getMinecraft().getRenderViewEntity();
        if (view != null) dist = Math.sqrt(view.getDistanceSq(x, y, z));
        // Loudness follows the pulse energy: a static snap, a stun-gun crack, a capacitor-bank bang.
        double lg = Math.log10(1 + energyJ * 20);
        float vol = (float) Math.max(0.25, Math.min(4.0, 0.35 + 0.85 * lg));
        float pitch = (float) Math.max(0.55, Math.min(1.8, 1.65 - 0.35 * lg)) + RND.nextFloat() * 0.12f;
        if (SOUNDS.size() < 64) {
            SOUNDS.add(new Delayed(t + dist / SOUND_SPEED, com.electrifiedded.archaiclib.haev.example.ree.ReeSounds.SPARK, x, y, z, vol, pitch));
            if (energyJ > 15) {
                SOUNDS.add(new Delayed(t + dist / SOUND_SPEED + 0.01, com.electrifiedded.archaiclib.haev.example.ree.ReeSounds.ZAP, x, y, z,
                        Math.min(4f, vol * 0.8f), Math.max(0.5f, pitch * 0.6f)));
            }
        }
    }

    public static void receiveHeat(boolean spans, long[] keys, float[] temps) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            double until = now() + 0.6;
            for (int i = 0; i < keys.length; i++) {
                if (spans) SPAN_HEAT.put((int) keys[i], new double[]{temps[i], until});
                else WIRE_HEAT.put(keys[i], new double[]{temps[i], until});
            }
        });
    }

    public static void receiveFx(int type, double x, double y, double z, float intensity, float seconds, int color) {
        Minecraft.getMinecraft().addScheduledTask(() -> addFx(type, x, y, z, intensity, seconds, color));
    }

    public static void addFx(int type, double x, double y, double z, float intensity, float seconds, int color) {
        double t = now();
        if (PLUMES.size() > 400) PLUMES.remove(0);
        if (type == ReeFxNetwork.FX_MOLTEN) {
            int n = 6 + (int) (intensity * 10);
            for (int i = 0; i < n && DROPS.size() < 600; i++) {
                double a = RND.nextDouble() * Math.PI * 2, sp = 0.4 + RND.nextDouble() * 1.6;
                DROPS.add(new Drop(x + RND.nextGaussian() * 0.05 * intensity, y, z + RND.nextGaussian() * 0.05 * intensity,
                        Math.cos(a) * sp, 0.5 + RND.nextDouble() * 1.8, Math.sin(a) * sp, 1300 + RND.nextDouble() * 500, t, color));
            }
            PLUMES.add(new Plume(ReeFxNetwork.FX_FLASH, x, y, z, 3 * intensity, 0.25f, t, RND.nextLong(), 0xFFE8B0));
            return;
        }
        PLUMES.add(new Plume(type, x, y, z, intensity, seconds, t, RND.nextLong(), color));
    }

    /** Advance client-side simulations and drop expired entries (called once per frame). */
    public static void tick(net.minecraft.world.World world) {
        double t = now();
        double dt = lastSim < 0 ? 0 : Math.min(0.1, t - lastSim);
        lastSim = t;
        Iterator<ArcView> ai = ARCS.values().iterator();
        while (ai.hasNext()) {
            ArcView v = ai.next();
            if (v.dying < 0 && t - v.lastSeen > WINDOW * 2.5) v.dying = t;
            if (v.dying >= 0 && t - v.dying > 0.15) ai.remove();
        }
        // Spark trains: a gap behind a charging capacitor fires as a jittered train at the rate the
        // circuit measured; each pulse is a fresh bolt with its own crack and flash.
        for (ArcView v : ARCS.values()) {
            if (v.kind != 3 || v.dying >= 0 || v.cur == null) continue;
            double rate = Math.min(MAX_VISUAL_RATE, v.rateHz);
            if (rate <= 0.05) { v.nextPulse = -1; continue; }
            if (v.nextPulse < 0 || v.nextPulse > t + 2 / rate) v.nextPulse = t + RND.nextDouble() / rate;
            int guard = 0;
            while (v.nextPulse <= t && guard++ < 4) {
                // Faster trains than drawn: each drawn bolt carries several real pulses' light.
                float e = (float) (v.pulseJ * Math.max(1, v.rateHz / rate));
                spark(v.cur, v.volts, v.toEarth, v.nextPulse, 1, e, 0.4f);
                v.nextPulse += -Math.log(1 - RND.nextDouble() * 0.95) / rate * 0.8 + 0.2 / rate;
            }
        }
        SPARKS.removeIf(s -> t - s.born() > 0.45);
        net.minecraft.client.audio.SoundHandler sh = Minecraft.getMinecraft().getSoundHandler();
        Iterator<Delayed> si = SOUNDS.iterator();
        while (si.hasNext()) {
            Delayed d = si.next();
            if (d.at() > t) continue;
            si.remove();
            if (sh != null && t - d.at() < 0.5) {
                sh.playSound(new net.minecraft.client.audio.PositionedSoundRecord(d.sound(), net.minecraft.util.SoundCategory.BLOCKS,
                        d.volume(), d.pitch(), d.x(), d.y(), d.z()));
            }
        }
        SPAN_HEAT.values().removeIf(h -> h[1] < t);
        WIRE_HEAT.values().removeIf(h -> h[1] < t);
        if (coronaUntil < t) CORONA.clear();
        PLUMES.removeIf(p -> p.age(t) > 1);
        // Molten droplets: ballistic, cooling by radiation, splatting on blocks.
        Iterator<Drop> di = DROPS.iterator();
        net.minecraft.util.math.BlockPos.MutableBlockPos mp = new net.minecraft.util.math.BlockPos.MutableBlockPos();
        while (di.hasNext()) {
            Drop d = di.next();
            if (t - d.born > 4 || d.tempC < 450) { di.remove(); continue; }
            if (!d.landed) {
                d.vy -= 9.8 * dt;
                double nx = d.x + d.vx * dt, ny = d.y + d.vy * dt, nz = d.z + d.vz * dt;
                mp.setPos(Math.floor(nx), Math.floor(ny), Math.floor(nz));
                if (world != null && world.getBlockState(mp).getMaterial().blocksMovement()) {
                    d.landed = true;
                    d.y = Math.floor(ny) + 1.005;
                    d.x = nx; d.z = nz;
                } else { d.x = nx; d.y = ny; d.z = nz; }
                d.tempC -= dt * 160;
            } else {
                d.tempC -= dt * 260;
            }
        }
    }

    public static void clear() {
        SPANS.replaceAll(List.of());
        ARCS.clear();
        SPARKS.clear();
        SOUNDS.clear();
        CORONA.clear();
        SPAN_HEAT.clear();
        WIRE_HEAT.clear();
        PLUMES.clear();
        DROPS.clear();
    }
}

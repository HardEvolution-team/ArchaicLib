package com.electrifiedded.archaiclib.haev.api.ree.arc;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import net.minecraft.world.World;

import java.util.List;

/**
 * World seam of the discharge physics (like {@code WireHeatSink}): the network manager asks it about
 * the surroundings of each bare conductor point and for a {@link Discharges.Probe} of the world, and
 * hands it every solve's discharges, live bare conductors and span temperatures. The glue sets fires,
 * shocks entities, boils water, plays sounds and syncs visuals; tests use {@link #NONE}.
 */
public interface DischargeSink {

    /**
     * Surroundings of a bare conductor point: earth it could strike (may be null), leakage to earth
     * when it touches or sits in a conductive body (∞ none), and the air.
     */
    record Env(Discharges.Earth earth, double leakOhms, boolean inWater, Discharges.Air air) {
        public static final Env NONE = new Env(null, Double.POSITIVE_INFINITY, false, Discharges.Air.STANDARD);
    }

    /** A bare point with its solved peak voltage to earth and the leakage current into its surroundings. */
    record Live(Discharges.Exposed cell, double volts, double leakAmps, boolean inWater) {}

    /** A span after a solve: temperature, RMS current, and whether it just melted through. */
    record SpanState(WireSpan span, double tempC, double amps, boolean molten) {}

    DischargeSink NONE = new DischargeSink() {
        @Override public Env environment(World world, double x, double y, double z) { return Env.NONE; }
        @Override public Discharges.Probe probe(World world) { return Discharges.Probe.AIR; }
        @Override public void apply(World world, Discharges.Result result, List<Live> live, double seconds) {}
        @Override public void spans(World world, List<SpanState> spans, double seconds) {}
    };

    Env environment(World world, double x, double y, double z);

    Discharges.Probe probe(World world);

    void apply(World world, Discharges.Result result, List<Live> live, double seconds);

    /** Span temperatures/currents after a solve (glow, smoke, insulation burn, melting). */
    void spans(World world, List<SpanState> spans, double seconds);
}

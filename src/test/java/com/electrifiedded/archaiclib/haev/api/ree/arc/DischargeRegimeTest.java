package com.electrifiedded.archaiclib.haev.api.ree.arc;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Discharges driven by the real time-domain circuit: the source decides spark train or arc. */
class DischargeRegimeTest {

    record Outcome(Discharges.Kind kind, double rateHz, double pulseJ, double amps, double polarity) {}

    /** A supply (emf, internal ohms, output capacitance) across a 1 cm air gap, n windows. */
    static Outcome run(Waveform emf, double rSource, double cOut, int windows) {
        List<Discharges.Exposed> cells = List.of(
                new Discharges.Exposed(1, 1, 0, 0, 0, 1, null),
                new Discharges.Exposed(2, 2, 0.01 + 2 * ArcPhysics.ELECTRODE_RADIUS, 0, 0, 0, null));
        Discharges d = new Discharges();
        Random rnd = new Random(7);
        Map<Integer, double[]> measured = new HashMap<>();
        double vc = 0, t = 0;
        double[] vPeak = {emf.valueAt(0.005) == 0 ? 1 : Math.abs(emf.valueAt(0.005))};
        vPeak[0] = 0;
        Outcome last = null;
        for (int w = 0; w < windows; w++) {
            Circuit c = new Circuit(3);
            c.add(new Component.VoltageSource(2, 0, emf));
            c.add(new Component.Resistor(2, 1, rSource));
            int cap = c.addComponent(new Component.Capacitor(1, 0, cOut, vc));
            c.observe(1);
            Map<Integer, Integer> comp = new HashMap<>();
            for (Discharges.Link l : d.links()) {
                comp.put(l.arcId(), c.addComponent(l.gap() != null ? l.gap().withNodes(1, 0) : new Component.Resistor(1, 0, l.ohms())));
            }
            t += 0.2;
            Circuit.Solution s = c.solveTransient(t, 0.2, 0, null);
            assertTrue(s.isValid());
            vc = s.componentFinalState(cap);
            measured.clear();
            for (Map.Entry<Integer, Integer> e : comp.entrySet()) {
                Circuit.GapStats g = s.gapStats(e.getValue());
                double[] m = new double[Discharges.M_LEN];
                m[Discharges.M_RMS] = s.componentCurrentRms(e.getValue());
                m[Discharges.M_PEAK] = g.peakAmps();
                m[Discharges.M_FIRES] = g.fires();
                m[Discharges.M_ON] = g.onFraction();
                m[Discharges.M_ENERGY] = g.energyJ();
                m[Discharges.M_MAX_PULSE] = g.maxPulseJ();
                m[Discharges.M_ON_END] = g.onAtEnd() ? 1 : 0;
                m[Discharges.M_POLARITY] = s.componentVoltageMean(e.getValue()) / Math.max(1e-9, s.componentVoltageRms(e.getValue()));
                m[Discharges.M_SECONDS] = g.seconds();
                measured.put(e.getKey(), m);
            }
            double vp = s.voltagePeak(1, 0);
            d.step(cells, k -> (int) k == 1 ? 1 : 0, (a, b) -> a == b ? 0 : vp, measured, Discharges.Air.STANDARD,
                    Discharges.Probe.AIR, 0.2, rnd);
            for (Discharges.Arc a : d.arcs()) last = new Outcome(a.kind, a.rateHz, a.pulseJ, a.amps, a.polarity);
        }
        return last;
    }

    @Test
    void multiplierGivesARapidSparkTrain() {
        // 60 kV DC behind 20 MΩ with 2 nF of stack capacitance across ~1 cm (~30 kV breakdown).
        Outcome o = run(Waveform.dc(60_000), 20e6, 2e-9, 6);
        assertEquals(Discharges.Kind.PULSED, o.kind(), o.toString());
        assertTrue(o.rateHz() > 20 && o.rateHz() < 200, "crackling train: " + o);
        assertTrue(o.pulseJ() > 0.3 && o.pulseJ() < 2, "½CV² per pulse: " + o);
        assertTrue(Math.abs(o.polarity()) > 0.8, "unipolar sawtooth (mean/RMS = √3/2): " + o);
    }

    @Test
    void stiffDcSupplyBurnsASteadyArc() {
        Outcome o = run(Waveform.dc(40_000), 4e5, 100e-12, 6);
        assertEquals(Discharges.Kind.ARC, o.kind(), o.toString());
        assertTrue(o.amps() > 0.05, "tens of mA: " + o);
    }

    @Test
    void acTransformerBurnsAnAlternatingArc() {
        Outcome o = run(Waveform.sine(45_000, 50), 6e5, 50e-12, 6);
        assertEquals(Discharges.Kind.ARC, o.kind(), o.toString());
        assertTrue(Math.abs(o.polarity()) < 0.3, "no DC component: " + o);
    }
}

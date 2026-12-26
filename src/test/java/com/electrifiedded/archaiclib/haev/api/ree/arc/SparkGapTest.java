package com.electrifiedded.archaiclib.haev.api.ree.arc;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The spark gap element: relaxation spark trains, sustained arcs, AC re-ignition. */
class SparkGapTest {

    /** A weak DC supply charging a capacitor across a gap: the classic relaxation spark generator. */
    @Test
    void weakDcSupplyGivesASparkTrainAtTheRcRate() {
        // 30 kV through 10 MΩ into 1 nF, gap breaks at 20 kV: τ = 10 ms, t = τ·ln(3) ≈ 11 ms → ~90 Hz.
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Waveform.dc(30_000)));
        c.add(new Component.Resistor(1, 2, 10e6));
        c.add(new Component.Capacitor(2, 0, 1e-9, 0));
        int g = c.addComponent(ArcPhysics.gap(20_000, 0.006, 0, 0).withNodes(2, 0));
        Circuit.Solution s = c.solveTransient(0.2, 0.2, 0, null);
        Circuit.GapStats st = s.gapStats(g);
        assertTrue(s.isValid());
        // The first charge is from 0 V, every later one from the residual: allow 60–110 Hz.
        assertTrue(st.rateHz() > 60 && st.rateHz() < 120, "spark rate " + st.rateHz());
        assertTrue(st.onFraction() < 0.1, "a spark train is mostly dark: " + st.onFraction());
        // Each pulse dumps ~½CV² = 0.2 J.
        assertEquals(0.2, st.maxPulseJ(), 0.08, "pulse energy");
        assertTrue(st.peakAmps() > 10, "a capacitor dump is a sharp current spike: " + st.peakAmps());
    }

    @Test
    void stiffSupplySustainsAnArc() {
        // 15 kV behind 500 kΩ (a neon-sign transformer's 30 mA): the gap breaks and stays lit.
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Waveform.dc(15_000)));
        c.add(new Component.Resistor(1, 2, 5e5));
        c.add(new Component.Capacitor(2, 0, 50e-12, 0));
        int g = c.addComponent(ArcPhysics.gap(10_000, 0.015, 0, 0).withNodes(2, 0));
        Circuit.GapStats st = c.solveTransient(0.2, 0.2, 0, null).gapStats(g);
        assertTrue(st.fires() >= 1 && st.fires() <= 3, "lit once and stays lit: " + st.fires());
        assertTrue(st.onFraction() > 0.9, "on fraction " + st.onFraction());
        assertTrue(st.onAtEnd());
        assertEquals(0.028, st.ampsAtEnd(), 0.006, "load line meets the Ayrton curve near 28 mA");
    }

    @Test
    void acArcReignitesEveryHalfCycle() {
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Waveform.sine(15_000, 50)));
        c.add(new Component.Resistor(1, 2, 3e5));
        int g = c.addComponent(ArcPhysics.gap(12_000, 0.01, 0, 0.04).withNodes(2, 0));
        Circuit.GapStats st = c.solveTransient(0.2, 0.2, 0, null).gapStats(g);
        // Ten cycles, twenty current zeros: it goes out and re-strikes on the hot channel each time.
        assertTrue(st.fires() >= 15 && st.fires() <= 22, "re-ignitions " + st.fires());
        assertTrue(st.onFraction() > 0.6, "burns most of each half-cycle: " + st.onFraction());
    }
}

package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-math tests for the Realistic Energy Engine circuit solver (MNA over complex numbers). No
 * Minecraft state — just known textbook circuits with analytic answers: a DC voltage divider, an
 * RC low-pass at a known frequency, and a full-bridge rectifier proving the diode iteration
 * produces a rectified (same-sign) output for either input polarity.
 */
class CircuitSolverTest {

    private static final double EPS = 1e-6;

    // ------------------------------------------------------------------
    // DC: resistive voltage divider
    // ------------------------------------------------------------------

    @Test
    void dcVoltageDivider() {
        // 12V source across two equal 1k resistors -> midpoint sits at 6V.
        // Nodes: 0 ground, 1 = +terminal, 2 = midpoint.
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Complex.real(12)));
        c.add(new Component.Resistor(1, 2, 1000));
        c.add(new Component.Resistor(2, 0, 1000));

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        assertEquals(12.0, s.voltageReal(1), EPS, "source node at 12V");
        assertEquals(6.0, s.voltageReal(2), EPS, "midpoint at half");

        // Source current = 12V / 2k = 6mA (sign per MNA branch convention; magnitude is what matters).
        assertEquals(0.006, Math.abs(s.sourceCurrent(0).re), EPS);
    }

    @Test
    void dcUnequalDivider() {
        // 10V across 1k + 3k -> midpoint at 10 * 3k/4k = 7.5V.
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Complex.real(10)));
        c.add(new Component.Resistor(1, 2, 1000));
        c.add(new Component.Resistor(2, 0, 3000));

        Circuit.Solution s = c.solveDC();
        assertEquals(7.5, s.voltageReal(2), EPS);
    }

    @Test
    void theveninSourceDeliversLoadAwarePower() {
        // Mirrors TileReeGenerator's model: an ideal 120V EMF in series with a 1 ohm output
        // resistance, feeding a 3 ohm load. Nodes: 0 gnd(=source -), 1 internal (EMF +), 2 load +.
        // I = 120 / (1 + 3) = 30A; V across the load = 30 * 3 = 90V; delivered power = 2700W.
        Circuit c = new Circuit(1);                   // just ground (node 0)
        int internal = c.newInternalNode();           // node 1, allocated like the tile does at stamp time
        int load = c.newInternalNode();               // node 2
        c.add(new Component.VoltageSource(internal, 0, Complex.real(120)));
        c.add(new Component.Resistor(internal, load, 1.0));   // output resistance
        c.add(new Component.Resistor(load, 0, 3.0));          // external load

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        double vLoad = s.voltageAcross(load, 0);
        double iSource = Math.abs(s.sourceCurrent(0).re);
        assertEquals(90.0, vLoad, EPS, "loaded terminal voltage = EMF * Rload/(Rout+Rload)");
        assertEquals(30.0, iSource, EPS, "current bounded by output + load resistance");
        assertEquals(2700.0, vLoad * iSource, 1e-3, "real power delivered to the load");
    }

    // ------------------------------------------------------------------
    // AC: RC low-pass, phasor magnitude at a known frequency
    // ------------------------------------------------------------------

    @Test
    void acRcLowPassAtCutoff() {
        // R = 1591.5 ohm, C = 100 nF -> fc = 1/(2 pi R C) ~= 1000 Hz.
        // At the cutoff frequency the output magnitude is 1/sqrt(2) of the input (-3 dB).
        double r = 1591.549;
        double cap = 100e-9;
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Complex.real(1.0))); // 1V input phasor
        c.add(new Component.Resistor(1, 2, r));
        c.add(new Component.Capacitor(2, 0, cap));

        Circuit.Solution s = c.solveAC(1000.0);
        assertTrue(s.isValid());
        double outMag = s.voltageAcross(2, 0);
        assertEquals(1.0 / Math.sqrt(2), outMag, 1e-3, "-3dB at the cutoff frequency");

        // Phase at cutoff should be about -45 degrees.
        double phaseDeg = Math.toDegrees(s.voltage(2).arg());
        assertEquals(-45.0, phaseDeg, 1.0);
    }

    // ------------------------------------------------------------------
    // Diodes: full-bridge rectifier
    // ------------------------------------------------------------------

    @Test
    void fullBridgeRectifierPositiveInput() {
        assertRectifies(12.0);
    }

    @Test
    void fullBridgeRectifierNegativeInput() {
        assertRectifies(-12.0);
    }

    /**
     * A 4-diode bridge: AC in across nodes {1,2}, DC out across nodes {3 (+), 4 (-)} into a load.
     * Whatever the sign of the input, the output node 3 must be the higher potential (rectified),
     * and the output magnitude should be the input minus about two diode drops.
     */
    private void assertRectifies(double inputVolts) {
        // Nodes: 0 gnd(=out-), 1 in+, 2 in-, 3 out+. Out- tied to ground for a reference.
        Circuit c = new Circuit(4);
        c.add(new Component.VoltageSource(1, 2, Complex.real(inputVolts)));
        // Bridge: D1 in+ -> out+, D2 in- -> out+, D3 out- -> in+, D4 out- -> in-.
        c.add(Component.Diode.silicon(1, 3)); // in+ to out+
        c.add(Component.Diode.silicon(2, 3)); // in- to out+
        c.add(Component.Diode.silicon(0, 1)); // out- to in+
        c.add(Component.Diode.silicon(0, 2)); // out- to in-
        c.add(new Component.Resistor(3, 0, 1000)); // load out+ -> out-

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        double vout = s.voltageReal(3); // out+ relative to out-(=ground)
        assertTrue(vout > 0, "rectified output positive regardless of input sign (got " + vout + ")");
        // ~ |Vin| - 2 * 0.7V drops, allow slack for on-resistance.
        assertEquals(Math.abs(inputVolts) - 1.4, vout, 0.5);
    }

    @Test
    void fullBridgeRectifiesAcInputToPositiveDc() {
        // The real case: an AC source through the bridge. A phasor solve can't switch diodes, so this
        // proves solveRectified (time-sampling) produces a positive DC average — the bridge working.
        Circuit c = new Circuit(4);
        c.add(new Component.VoltageSource(1, 2, Complex.real(12))); // 12V peak AC across in+/in-
        c.add(Component.Diode.silicon(1, 3));
        c.add(Component.Diode.silicon(2, 3));
        c.add(Component.Diode.silicon(0, 1));
        c.add(Component.Diode.silicon(0, 2));
        c.add(new Component.Resistor(3, 0, 1000));

        Circuit.Solution s = c.solveRectified(50.0);
        assertTrue(s.isValid());
        double vout = s.voltageReal(3);
        // Full-wave mean of |12·sinθ| minus ~2 diode drops. Mean of |sin| is 2/π ≈ 0.637, so the
        // averaged output is well above zero and below the peak — the signature of rectification.
        assertTrue(vout > 3.0 && vout < 11.0, "AC rectified to a positive DC average (got " + vout + ")");
    }

    @Test
    void npnBaseControlsCollectorCurrent() {
        Circuit on = new Circuit(4);
        on.add(new Component.VoltageSource(1, 0, Complex.real(12)));
        on.add(new Component.VoltageSource(2, 0, Complex.real(1.0)));
        on.add(new Component.Resistor(1, 3, 100));
        on.add(new Component.TransistorNpn(3, 2, 0, 100, 0.68, 1000, 1e9));
        Circuit.Solution onSolution = on.solveDC();
        assertTrue(onSolution.isValid());
        assertTrue(onSolution.voltageReal(3) < 6, "forward-biased base drives collector low");

        Circuit off = new Circuit(4);
        off.add(new Component.VoltageSource(1, 0, Complex.real(12)));
        off.add(new Component.Resistor(1, 3, 100));
        off.add(new Component.TransistorNpn(3, 2, 0, 100, 0.68, 1000, 1e9));
        Circuit.Solution offSolution = off.solveDC();
        assertTrue(offSolution.isValid());
        assertEquals(12, offSolution.voltageReal(3), 1e-4, "unbiased base leaves collector open");
    }
}

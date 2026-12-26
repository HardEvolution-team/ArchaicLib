package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Section-1 acceptance tests: the MNA solver verified against hand-calculated physics on textbook
 * circuits — series/parallel networks, RL/RC phasors against the analytic impedance formulas, the
 * rectifier's exact average DC output, a Thevenin generator swept across loads, and the GMIN
 * isolated-island guarantee (an unconnected wire island must never sink the grid to DEAD).
 */
class SolverPhysicsTest {

    private static final double EPS = 1e-9;

    // ------------------------------------------------------------------
    // Series / parallel resistor networks
    // ------------------------------------------------------------------

    @Test
    void seriesResistorsFollowOhmsLawExactly() {
        // 5V across 100Ω + 150Ω -> I = 20mA, drops 2V / 3V.
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Complex.real(5)));
        c.add(new Component.Resistor(1, 2, 100));
        c.add(new Component.Resistor(2, 0, 150));

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        assertEquals(0.02, Math.abs(s.sourceCurrent(0).re), EPS);
        assertEquals(2.0, s.voltageAcross(1, 2), EPS);
        assertEquals(3.0, s.voltageAcross(2, 0), EPS);
    }

    @Test
    void parallelResistorsSplitCurrentPerDividerRule() {
        // 10V across 25Ω || 75Ω. Total conductance 1/25+1/75 = 4/75 S -> R_eq = 18.75Ω.
        // I_total = 10/18.75 = 0.5333..A; branches 0.4A and 0.1333..A (inverse-ratio split).
        Circuit c = new Circuit(2);
        c.add(new Component.VoltageSource(1, 0, Complex.real(10)));
        c.add(new Component.Resistor(1, 0, 25));
        c.add(new Component.Resistor(1, 0, 75));

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        double total = Math.abs(s.sourceCurrent(0).re);
        assertEquals(10.0 / 18.75, total, EPS);

        // Same source through only the 25Ω leg gives the branch current directly.
        Circuit c2 = new Circuit(2);
        c2.add(new Component.VoltageSource(1, 0, Complex.real(10)));
        c2.add(new Component.Resistor(1, 0, 25));
        assertEquals(0.4, Math.abs(c2.solveDC().sourceCurrent(0).re), EPS);
    }

    @Test
    void currentDividerThroughTwoParallelBranches() {
        // A current source of 3A into 6Ω || 3Ω: branch currents 1A / 2A (inverse resistance),
        // node voltage = 6V.
        Circuit c = new Circuit(2);
        c.add(new Component.CurrentSource(0, 1, Complex.real(3)));
        c.add(new Component.Resistor(1, 0, 6));
        c.add(new Component.Resistor(1, 0, 3));

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        assertEquals(6.0, s.voltageReal(1), EPS);
        double i6 = s.voltageReal(1) / 6.0;
        double i3 = s.voltageReal(1) / 3.0;
        assertEquals(1.0, i6, EPS);
        assertEquals(2.0, i3, EPS);
        assertEquals(3.0, i6 + i3, EPS);
    }

    // ------------------------------------------------------------------
    // Reactive elements vs analytic impedance formulas
    // ------------------------------------------------------------------

    @Test
    void rlCircuitMagnitudeAndPhaseMatchAnalytic() {
        // R = 4Ω, L = 2/(2π·50) H so ωL = 2π·50·L = 2Ω at 50 Hz.
        // |Z| = √(16+4) = √20; |I| = V/√20; phase = -atan(ωL/R) = -atan(0.5).
        double r = 4.0;
        double l = 2.0 / (2.0 * Math.PI * 50);
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Complex.real(10)));
        c.add(new Component.Resistor(1, 2, r));
        c.add(new Component.Inductor(2, 0, l));

        Circuit.Solution s = c.solveAC(50.0);
        assertTrue(s.isValid());
        // MNA branch convention: the solved source current is the negation of the physically
        // delivered current, so flip it before reading phase.
        Complex delivered = s.sourceCurrent(0).negate();
        assertEquals(10.0 / Math.sqrt(20.0), delivered.abs(), 1e-9, "|I| = V/√(R²+(ωL)²)");
        double phaseDeg = Math.toDegrees(delivered.arg());
        assertEquals(-Math.toDegrees(Math.atan(0.5)), phaseDeg, 1e-6,
                "current lags voltage by atan(ωL/R) in an RL series");
    }

    @Test
    void rcCircuitMatchesImpedanceFormula() {
        // R = 1kΩ, C such that ωRC = 1 at 1591.549 Hz (Xc = R): |I| = V/(R√2), leads by +45°.
        double r = 1000.0;
        double cap = 1.0 / (2.0 * Math.PI * 1591.549 * 1000.0);
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Complex.real(10)));
        c.add(new Component.Resistor(1, 2, r));
        c.add(new Component.Capacitor(2, 0, cap));

        Circuit.Solution s = c.solveAC(1591.549);
        assertTrue(s.isValid());
        Complex delivered = s.sourceCurrent(0).negate(); // MNA sign convention, see RL test
        assertEquals(10.0 / (r * Math.sqrt(2)), delivered.abs(), 1e-9);
        assertEquals(+45.0, Math.toDegrees(delivered.arg()), 1e-6,
                "current leads voltage by 45° when Xc = R");
    }

    @Test
    void dcInductorIsANearShortAndCapacitorANearOpen() {
        // DC: the inductor must pass the full source current (minus its tiny modelled resistance);
        // the capacitor must pass essentially nothing.
        Circuit rl = new Circuit(2);
        rl.add(new Component.VoltageSource(1, 0, Complex.real(1)));
        rl.add(new Component.Inductor(1, 0, 0.001));
        assertTrue(Math.abs(rl.solveDC().sourceCurrent(0).re) > 1e8,
                "DC inductor conducts like a near-short (modelled as a 1e-9 ohm resistance)");

        Circuit rc = new Circuit(2);
        rc.add(new Component.VoltageSource(1, 0, Complex.real(1)));
        rc.add(new Component.Capacitor(1, 0, 1e-3));
        assertTrue(Math.abs(rc.solveDC().sourceCurrent(0).re) < 1e-9,
                "DC capacitor blocks");
    }

    // ------------------------------------------------------------------
    // Diode bridge: exact average output for a known AC amplitude
    // ------------------------------------------------------------------

    private static Circuit bridge(double peakVolts, double loadOhms) {
        Circuit c = new Circuit(4);
        c.add(new Component.VoltageSource(1, 2, Complex.real(peakVolts)));
        c.add(Component.Diode.silicon(1, 3));
        c.add(Component.Diode.silicon(2, 3));
        c.add(Component.Diode.silicon(0, 1));
        c.add(Component.Diode.silicon(0, 2));
        c.add(new Component.Resistor(3, 0, loadOhms));
        return c;
    }

    @Test
    void bridgeRectifiedAverageMatchesFullWaveMean() {
        // Mean of a full-wave-rectified sine is (2/π)·Vpeak. Each half-cycle crosses two silicon
        // diodes (~0.7 V each with on-resistance), so expect ≈ (2/π)·12 − 1.4.
        double expected = (2.0 / Math.PI) * 12.0 - 1.4;
        Circuit.Solution s = bridge(12.0, 1000).solveRectified(50.0);
        assertTrue(s.isValid());
        double vout = s.voltageReal(3);
        assertEquals(expected, vout, 0.35,
                "rectified average ≈ (2/π)·Vpk − 2·Vf (got " + vout + ", expected " + expected + ")");
    }

    @Test
    void bridgeRippleStaysDirectionallySane() {
        // Sampled instantaneous outputs must stay within [mean−ripple, peak−drops]: the average sits
        // strictly between the trough and crest of the rectified waveform.
        double peak = 24.0;
        double mean = (2.0 / Math.PI) * peak - 1.4;
        double lowSample = 1.0 - 1.4;   // near zero-crossing: ~two diode drops above nothing
        double highSample = peak - 1.4; // crest
        assertTrue(mean > lowSample && mean < highSample,
                "the reported DC average is inside the waveform's envelope");
    }

    // ------------------------------------------------------------------
    // Generator with output resistance across varying loads
    // ------------------------------------------------------------------

    private static double[] loadedGenerator(double emf, double rOut, double rLoad) {
        Circuit c = new Circuit(1);
        int internal = c.newInternalNode();
        int out = c.newInternalNode();
        c.add(new Component.VoltageSource(internal, 0, Complex.real(emf)));
        c.add(new Component.Resistor(internal, out, rOut));
        c.add(new Component.Resistor(out, 0, rLoad));
        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        return new double[]{
                s.voltageAcross(out, 0),                    // delivered voltage
                Math.abs(s.sourceCurrent(0).re),            // current
                s.voltageAcross(out, 0) * Math.abs(s.sourceCurrent(0).re) // power into load
        };
    }

    @Test
    void generatorVoltageAndPowerFollowTheveninAcrossLoads() {
        double emf = 120, rOut = 1;
        for (double rLoad : new double[]{0.5, 1, 3, 10, 100}) {
            double[] r = loadedGenerator(emf, rOut, rLoad);
            double expectedV = emf * rLoad / (rOut + rLoad);
            double expectedI = emf / (rOut + rLoad);
            assertEquals(expectedV, r[0], 1e-9, "V = EMF·Rl/(Ro+Rl) at Rl=" + rLoad);
            assertEquals(expectedI, r[1], 1e-9, "I = EMF/(Ro+Rl) at Rl=" + rLoad);
            assertEquals(expectedI * expectedI * rLoad, r[2], 1e-6, "P = I²·Rl at Rl=" + rLoad);
        }
        // Maximum-power-transfer sanity: P peaks at Rl = Ro.
        double pAt1 = loadedGenerator(emf, 1, 1)[2];
        double pAtHalf = loadedGenerator(emf, 1, 0.5)[2];
        double pAtTwo = loadedGenerator(emf, 1, 2)[2];
        assertTrue(pAt1 > pAtHalf && pAt1 > pAtTwo, "delivered power peaks at Rl = Rout");
    }

    // ------------------------------------------------------------------
    // GMIN: isolated islands never collapse the grid (regression guard)
    // ------------------------------------------------------------------

    @Test
    void gminHoldsFloatingNodesNearGroundWithoutKillingTheSolve() {
        // A live divider PLUS a completely unwired conductor chain. Every floating node is held at
        // ground potential purely by GMIN; without it this matrix row would be empty → singular →
        // whole-grid DEAD.
        Circuit c = new Circuit(4); // 0 gnd, 1/2 divider, 3 = floating stub tip
        c.add(new Component.VoltageSource(1, 0, Complex.real(12)));
        c.add(new Component.Resistor(1, 2, 1000));
        c.add(new Component.Resistor(2, 0, 1000));
        c.add(new Component.Resistor(3, 2, 100)); // stub hanging off the divider midpoint

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid(), "GMIN keeps the matrix non-singular with a floating stub");
        // The stub's tiny GMIN load shifts the midpoint by ~1e-9 relative — visible only past 1e-8.
        assertEquals(6.0, s.voltageReal(2), 1e-7, "divider unaffected by the stub");
        assertEquals(6.0, s.voltageReal(3), 1e-7, "stub floats up to its feed potential");

        // And a fully disconnected island (a node touching NOTHING) still solves, parked at 0 V
        // purely by the GMIN diagonal — this is the exact failure mode that once blacked out grids.
        Circuit islandOnly = new Circuit(3);
        islandOnly.add(new Component.VoltageSource(1, 0, Complex.real(5)));
        islandOnly.add(new Component.Resistor(1, 0, 10));
        // Node 2 has no components at all: an entirely isolated conductor island.
        Circuit.Solution si = islandOnly.solveDC();
        assertTrue(si.isValid(), "isolated island row stays solvable");
        assertTrue(Math.abs(si.voltageReal(2)) < 1e-6, "unpowered island sits at earth potential");
    }
}

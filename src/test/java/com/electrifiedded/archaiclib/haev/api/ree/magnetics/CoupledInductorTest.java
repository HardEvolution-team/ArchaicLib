package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.Complex;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that two coupled winding branches on one core behave as a transformer in the MNA solve — the
 * whole point of the coupled-inductor extension. An AC source drives the primary; the secondary,
 * sharing a {@code coreId}, develops a voltage in the turns ratio, and DC couples nothing.
 */
class CoupledInductorTest {

    // Node map: 0 = ground, 1 = primary hot, 2 = secondary hot.
    // Primary winding: node1 -> ground. Secondary winding: node2 -> ground, loaded by a resistor.

    private static Circuit transformer(double lPri, double lSec, double loadOhms) {
        Circuit c = new Circuit(3);
        // AC source across the primary (node 1 to ground).
        c.add(new Component.VoltageSource(1, 0, Complex.real(120)));
        // Primary + secondary windings share coreId 0 → they couple.
        c.add(new Component.WindingBranch(1, 0, 0.01, lPri, 0));
        c.add(new Component.WindingBranch(2, 0, 0.01, lSec, 0));
        // Secondary load.
        c.add(new Component.Resistor(2, 0, loadOhms));
        return c;
    }

    @Test
    void stepUpRaisesSecondaryVoltage() {
        // Secondary with 4× the inductance (2× the turns, since L ∝ N²) → ~2× the voltage.
        double lPri = 1.0;
        double lSec = 4.0;               // N2/N1 = sqrt(Lsec/Lpri) = 2
        Circuit c = transformer(lPri, lSec, 1e6); // near open-circuit secondary
        Circuit.Solution s = c.solveAC(50);
        assertTrue(s.isValid());
        double vPri = s.voltageAcross(1, 0);
        double vSec = s.voltageAcross(2, 0);
        assertEquals(2.0, vSec / vPri, 0.15, "secondary steps up by the turns ratio √(Lsec/Lpri)=2");
    }

    @Test
    void stepDownLowersSecondaryVoltage() {
        double lPri = 4.0;
        double lSec = 1.0;               // N2/N1 = 0.5
        Circuit c = transformer(lPri, lSec, 1e6);
        Circuit.Solution s = c.solveAC(50);
        assertTrue(s.isValid());
        double ratio = s.voltageAcross(2, 0) / s.voltageAcross(1, 0);
        assertEquals(0.5, ratio, 0.1, "secondary steps down by the turns ratio 0.5");
    }

    @Test
    void dcDoesNotCouple() {
        // A transformer passes no steady DC to the secondary (dΦ/dt = 0).
        Circuit c = transformer(1.0, 4.0, 1000);
        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        double vSec = s.voltageAcross(2, 0);
        assertTrue(vSec < 1.0, "DC induces (almost) nothing on the secondary (got " + vSec + " V)");
    }
}

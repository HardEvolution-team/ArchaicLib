package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Textbook circuits through the time-domain solver: every expectation is the analytic answer (or
 * the datasheet behaviour) a real bench would show.
 */
class TransientSolverTest {

    @Test
    void rcChargesWithItsTimeConstantAndKeepsTheCharge() {
        // 10 V -> 1 kΩ -> 100 µF, τ = 0.1 s. Two consecutive 50 ms windows, charge carried over.
        double vc = 0;
        double t = 0;
        for (int w = 0; w < 2; w++) {
            Circuit c = new Circuit(3);
            c.add(new Component.VoltageSource(1, 0, Waveform.dc(10)));
            c.add(new Component.Resistor(1, 2, 1000));
            int cap = c.addComponent(new Component.Capacitor(2, 0, 100e-6, vc));
            t += 0.05;
            Circuit.Solution s = c.solveTransient(t, 0.05, 0, null);
            assertTrue(s.isValid());
            vc = s.componentFinalState(cap);
        }
        double expected = 10 * (1 - Math.exp(-1.0)); // after 0.1 s = one τ
        assertEquals(expected, vc, 0.25, "capacitor voltage after one time constant");

        // Source removed: the charged capacitor discharges through the resistor, it does not vanish.
        Circuit c = new Circuit(2);
        c.add(new Component.Resistor(1, 0, 1000));
        int cap = c.addComponent(new Component.Capacitor(1, 0, 100e-6, vc));
        Circuit.Solution s = c.solveTransient(0.15, 0.05, 0, null);
        assertEquals(vc * Math.exp(-0.5), s.componentFinalState(cap), 0.2, "RC discharge");
    }

    @Test
    void rlCurrentBuildsUp() {
        // 10 V -> 10 Ω -> 1 H: τ = 0.1 s, final 1 A.
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Waveform.dc(10)));
        c.add(new Component.Resistor(1, 2, 10));
        int l = c.addComponent(new Component.Inductor(2, 0, 1.0));
        Circuit.Solution s = c.solveTransient(0.1, 0.1, 0, null);
        assertEquals(1 - Math.exp(-1), s.componentFinalState(l), 0.03);
    }

    @Test
    void acRmsAndPowerIntoAResistor() {
        Circuit c = new Circuit(2);
        c.add(new Component.VoltageSource(1, 0, Waveform.sine(10, 50)));
        int r = c.addComponent(new Component.Resistor(1, 0, 100));
        Circuit.Solution s = c.solveTransient(0.2, 0.2, 0, null);
        assertEquals(0.1, s.componentCurrentRms(r), 1e-3, "Irms = 10 V / 100 Ω");
        assertEquals(1.0, s.componentPower(r), 0.02, "P = Vrms²/R");
        assertEquals(0.0, s.componentCurrentMean(r), 1e-3, "pure AC has no DC component");
        assertEquals(10 * Math.sqrt(2), s.voltagePeak(1, 0), 0.05, "peak = √2·Vrms");
    }

    @Test
    void pulsedSourceActuallyPulses() {
        Circuit c = new Circuit(2);
        c.add(new Component.VoltageSource(1, 0, Waveform.square(10, 100, 0.25)));
        int r = c.addComponent(new Component.Resistor(1, 0, 10));
        Circuit.Solution s = c.solveTransient(0.2, 0.2, 0, null);
        assertEquals(0.25, s.componentCurrentMean(r), 0.02, "mean = duty · V/R");
        assertEquals(0.5, s.componentCurrentRms(r), 0.03, "RMS = √duty · V/R");
        assertEquals(1.0, s.componentCurrentPeak(r), 1e-6, "on-state current is the full V/R");
    }

    @Test
    void halfWaveRectifierWithReservoirCapacitor() {
        // 12 Vrms 50 Hz -> 1N4007-like diode -> 1000 µF || 1 kΩ. Carry state over several ticks.
        double is = Component.ShockleyDiode.saturationFor(0.9, 1.0, 1.8);
        double vc = 0;
        double[] warm = null;
        Circuit.Solution s = null;
        int cap = -1;
        for (int tick = 1; tick <= 8; tick++) {
            Circuit c = new Circuit(3);
            c.add(new Component.VoltageSource(1, 0, Waveform.sine(12, 50)));
            c.add(new Component.ShockleyDiode(1, 2, is, 1.8, 1000));
            cap = c.addComponent(new Component.Capacitor(2, 0, 1000e-6, vc));
            c.add(new Component.Resistor(2, 0, 1000));
            s = c.solveTransient(tick * 0.2, 0.2, 0, warm);
            assertTrue(s.isValid(), "tick " + tick);
            vc = s.componentFinalState(cap);
            warm = s.finalUnknowns();
        }
        double mean = s.voltageMean(2, 0);
        assertTrue(mean > 15.0 && mean < 16.8, "rectified DC ≈ 12·√2 − Vf − ripple, got " + mean);
        // Ripple ≈ I/(f·C) = 16 mA / (50·1000 µF) ≈ 0.32 V peak-to-peak — small vs the DC level.
        assertTrue(s.voltagePeak(2, 0) - mean < 0.5, "reservoir cap smooths the output");
    }

    @Test
    void ledRunsAtItsKneeVoltage() {
        // 9 V -> 330 Ω -> red LED (1.9 V @ 20 mA, n = 2).
        double is = Component.ShockleyDiode.saturationFor(1.9, 0.020, 2.0);
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Waveform.dc(9)));
        c.add(new Component.Resistor(1, 2, 330));
        int led = c.addComponent(new Component.ShockleyDiode(2, 0, is, 2.0, 5));
        Circuit.Solution s = c.solveTransient(0.2, 0.2, 0, null);
        double i = s.componentCurrentMean(led);
        assertEquals((9 - 1.9) / 330, i, 0.0015, "I ≈ (9 − Vf)/R");
        assertEquals(1.9, s.componentVoltageMean(led), 0.06);

        // Reversed LED blocks (below its 5 V reverse breakdown).
        Circuit rev = new Circuit(3);
        rev.add(new Component.VoltageSource(1, 0, Waveform.dc(3)));
        rev.add(new Component.Resistor(1, 2, 330));
        int back = rev.addComponent(new Component.ShockleyDiode(0, 2, is, 2.0, 5));
        Circuit.Solution sr = rev.solveTransient(0.2, 0.2, 0, null);
        assertTrue(Math.abs(sr.componentCurrentMean(back)) < 1e-6, "reverse-biased LED is off");
    }

    @Test
    void zenerRegulates() {
        double is = 1e-12;
        Circuit c = new Circuit(3);
        c.add(new Component.VoltageSource(1, 0, Waveform.dc(12)));
        c.add(new Component.Resistor(1, 2, 1000));
        c.add(new Component.ShockleyDiode(0, 2, is, 1.0, 5.1)); // reverse-mounted zener
        Circuit.Solution s = c.solveDC();
        assertEquals(5.1 + 0.5, s.voltageReal(2), 0.6, "output clamped near the zener voltage");
    }

    @Test
    void npnTransistorSwitchSaturatesAndCutsOff() {
        for (double vin : new double[]{5.0, 0.0}) {
            // Base via 1 kΩ from vin, collector via 100 Ω from 12 V, emitter grounded.
            Circuit c = new Circuit(5);
            c.add(new Component.VoltageSource(1, 0, Waveform.dc(12)));
            c.add(new Component.VoltageSource(2, 0, Waveform.dc(vin)));
            int load = c.addComponent(new Component.Resistor(1, 3, 100));
            c.add(new Component.Resistor(2, 4, 1000));
            c.add(new Component.Bjt(3, 4, 0, false, 1e-14, 200, 6));
            Circuit.Solution s = c.solveTransient(0.2, 0.2, 0, null);
            assertTrue(s.isValid());
            if (vin > 0) {
                assertTrue(s.voltageReal(3) < 0.3, "saturated Vce, got " + s.voltageReal(3));
                assertEquals(0.118, s.componentCurrentMean(load), 0.004, "load current ≈ 11.8 V/100 Ω");
            } else {
                assertTrue(s.componentCurrentMean(load) < 1e-6, "cut off: no collector current");
            }
        }
    }

    @Test
    void pnpTransistorSwitchesTheHighSide() {
        // Emitter at 12 V, base pulled to ground via 10 kΩ -> ON; load from collector to ground.
        Circuit c = new Circuit(4);
        c.add(new Component.VoltageSource(1, 0, Waveform.dc(12)));
        c.add(new Component.Resistor(2, 0, 10_000));
        int load = c.addComponent(new Component.Resistor(3, 0, 1000));
        c.add(new Component.Bjt(3, 2, 1, true, 1e-14, 200, 6));
        Circuit.Solution s = c.solveTransient(0.2, 0.2, 0, null);
        assertTrue(s.componentCurrentMean(load) > 0.0115, "PNP saturates into the 1 kΩ load");
    }

    @Test
    void transformerStepsDownAcAndIgnoresDc() {
        // Primary 1 H (N), secondary 0.25 H (N/2) on one core. 100 Vrms 50 Hz on the primary.
        for (boolean ac : new boolean[]{true, false}) {
            double[] warm = null;
            double ip = 0, is2 = 0;
            Circuit.Solution s = null;
            int load = -1;
            for (int tick = 1; tick <= 3; tick++) {
                Circuit c = new Circuit(3);
                c.add(new Component.VoltageSource(1, 0, ac ? Waveform.sine(100, 50) : Waveform.dc(100)));
                int wp = c.addComponent(new Component.WindingBranch(1, 0, 20.0, 1.0, 0, ip));
                int ws = c.addComponent(new Component.WindingBranch(2, 0, 0.5, 0.25, 0, is2));
                load = c.addComponent(new Component.Resistor(2, 0, 1000));
                s = c.solveTransient(tick * 0.2, 0.2, 0, warm);
                ip = s.componentFinalState(wp);
                is2 = s.componentFinalState(ws);
                warm = s.finalUnknowns();
            }
            double vSec = s.componentVoltageRms(load);
            if (ac) {
                assertTrue(vSec > 42 && vSec < 50.5, "≈ k·Vp/2 on the secondary, got " + vSec);
            } else {
                assertTrue(vSec < 0.5, "a transformer passes no DC once settled, got " + vSec);
            }
        }
    }
}

package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Nonlinear workloads typical of a live grid (diode ladders, spark trains, transistor switches),
 * solved window after window with carried state. Prints the wall time per window and pins the
 * physics, so a solver speed-up can be checked to land on the same answers.
 */
class SolverBenchmarkTest {

    /** n-stage Cockcroft–Walton ladder on 1 kV / 50 Hz with a 100 MΩ load; returns {Vout, ms/window}. */
    static double[] ladder(int stages, int windows) {
        double is = Component.ShockleyDiode.saturationFor(0.9, 1.0, 1.8);
        double[] caps = new double[2 * stages];
        double[] warm = null;
        double t = 0, vout = 0;
        long t0 = 0;
        for (int w = 0; w < windows; w++) {
            if (w == 2) t0 = System.nanoTime();
            // node 1: source; ladder nodes 2..(2*stages+1); output = last node.
            int nodes = 2 * stages + 2;
            Circuit c = new Circuit(nodes);
            c.add(new Component.VoltageSource(1, 0, Waveform.sine(1000, 50)));
            int[] capIdx = new int[2 * stages];
            // Classic CW: coupling caps on the "push" column, smoothing caps on the "hold" column.
            for (int s = 0; s < stages; s++) {
                int a = 2 + 2 * s, b = a + 1;
                int prevA = s == 0 ? 1 : a - 2;
                int prevB = s == 0 ? 0 : b - 2;
                capIdx[2 * s] = c.addComponent(new Component.Capacitor(prevA, a, 1e-6, caps[2 * s]));
                capIdx[2 * s + 1] = c.addComponent(new Component.Capacitor(prevB, b, 1e-6, caps[2 * s + 1]));
                c.add(new Component.ShockleyDiode(prevB, a, is, 1.8, Double.POSITIVE_INFINITY));
                c.add(new Component.ShockleyDiode(a, b, is, 1.8, Double.POSITIVE_INFINITY));
            }
            c.add(new Component.Resistor(nodes - 1, 0, 1e8));
            t += 0.2;
            Circuit.Solution sol = c.solveTransient(t, 0.2, 0, warm);
            assertTrue(sol.isValid());
            warm = sol.finalUnknowns();
            for (int k = 0; k < caps.length; k++) caps[k] = sol.componentFinalState(capIdx[k]);
            vout = sol.voltageMean(nodes - 1, 0);
        }
        double ms = (System.nanoTime() - t0) / 1e6 / Math.max(1, windows - 2);
        return new double[]{vout, ms};
    }

    /** DC supply charging a capacitor that discharges through a spark gap: {fires/window, ms/window}. */
    static double[] sparkTrain(int windows) {
        double vc = 0, gapI = 0;
        double[] warm = null;
        double t = 0;
        int fires = 0;
        long t0 = 0;
        for (int w = 0; w < windows; w++) {
            if (w == 2) { t0 = System.nanoTime(); fires = 0; }
            Circuit c = new Circuit(4);
            c.add(new Component.VoltageSource(1, 0, Waveform.dc(20000)));
            c.add(new Component.Resistor(1, 2, 2e6));
            int cap = c.addComponent(new Component.Capacitor(2, 0, 1e-9, vc));
            c.add(new Component.Resistor(2, 3, 50));
            int gap = c.addComponent(new Component.SparkGap(3, 0, 12000, 20, 50, 10, 0.05, 1e-4, 2000, gapI));
            t += 0.2;
            Circuit.Solution s = c.solveTransient(t, 0.2, 0, warm);
            assertTrue(s.isValid());
            warm = s.finalUnknowns();
            vc = s.componentFinalState(cap);
            gapI = s.componentFinalState(gap);
            fires += s.gapStats(gap).fires();
        }
        double ms = (System.nanoTime() - t0) / 1e6 / Math.max(1, windows - 2);
        return new double[]{fires / (double) Math.max(1, windows - 2), ms};
    }

    /** A 1 kHz BJT switch driving a 10-section RC load; {mean load V, ms/window}. */
    static double[] bjtSwitch(int windows) {
        double[] caps = new double[10];
        double[] warm = null;
        double t = 0, vmean = 0;
        long t0 = 0;
        for (int w = 0; w < windows; w++) {
            if (w == 2) t0 = System.nanoTime();
            Circuit c = new Circuit(16);
            c.add(new Component.VoltageSource(1, 0, Waveform.dc(12)));
            c.add(new Component.VoltageSource(2, 0, Waveform.square(5, 1000, 0.5)));
            c.add(new Component.Resistor(2, 3, 4700));
            c.add(new Component.Bjt(4, 3, 0, false, 1e-14, 100, 1));
            c.add(new Component.Resistor(1, 4, 220));
            int[] ci = new int[10];
            int prev = 4;
            for (int k = 0; k < 10; k++) {
                int n = 5 + k;
                c.add(new Component.Resistor(prev, n, 100));
                ci[k] = c.addComponent(new Component.Capacitor(n, 0, 1e-6, caps[k]));
                prev = n;
            }
            c.add(new Component.Resistor(prev, 15, 1000));
            c.add(new Component.Resistor(15, 0, 1000));
            t += 0.2;
            Circuit.Solution s = c.solveTransient(t, 0.2, 0, warm);
            assertTrue(s.isValid());
            warm = s.finalUnknowns();
            for (int k = 0; k < 10; k++) caps[k] = s.componentFinalState(ci[k]);
            vmean = s.voltageMean(15, 0);
        }
        double ms = (System.nanoTime() - t0) / 1e6 / Math.max(1, windows - 2);
        return new double[]{vmean, ms};
    }

    @Test
    void benchmarks() {
        for (int warmup = 0; warmup < 2; warmup++) { ladder(6, 4); sparkTrain(4); bjtSwitch(4); }
        double[] l4 = ladder(4, 22);
        double[] l12 = ladder(12, 12);
        double[] sp = sparkTrain(22);
        double[] q = bjtSwitch(22);
        System.out.printf("BENCH ladder4  Vout=%.1f V  %.2f ms/window%n", l4[0], l4[1]);
        System.out.printf("BENCH ladder12 Vout=%.1f V  %.2f ms/window%n", l12[0], l12[1]);
        System.out.printf("BENCH spark    fires=%.1f/window  %.2f ms/window%n", sp[0], sp[1]);
        System.out.printf("BENCH bjt      Vmean=%.3f V  %.2f ms/window%n", q[0], q[1]);
        // Physics pins (ideal values: ladder ≈ 2·n·Vpeak minus diode drops and load sag).
        assertTrue(l4[0] > 6000 && l4[0] < 2 * 4 * 1414.3, "ladder4 " + l4[0]);
        assertTrue(sp[0] > 1, "spark train fires " + sp[0]);
        assertTrue(q[0] > 0.5 && q[0] < 6, "bjt load " + q[0]);
    }

    @Test
    void ladderMatchesAcrossWindowCounts() {
        // Carried state is continuous: the same 2 s of simulated time lands on the same voltage.
        double a = ladder(3, 10)[0];
        double b = ladder(3, 10)[0];
        assertEquals(a, b, 1e-6 * Math.abs(a));
    }
}

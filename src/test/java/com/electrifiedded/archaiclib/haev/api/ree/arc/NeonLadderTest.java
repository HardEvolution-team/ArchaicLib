package com.electrifiedded.archaiclib.haev.api.ree.arc;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** A neon transformer on horns too far apart for it: only a flame at the throat starts the arc, which then climbs. */
class NeonLadderTest {
    private record Run(int strikes, double top, double peakBurning) {}

    private static Run run(int candleWindows) {
        List<Discharges.Exposed> cells = new ArrayList<>();
        for (int i = 0; i <= 48; i++) {
            double y = i / 32.0, half = 0.010 + 0.08 * y / 1.5;
            cells.add(new Discharges.Exposed(i, 1, 1, -half, y, 0, 1, null));
            cells.add(new Discharges.Exposed(100 + i, 2, 2, half, y, 0, 2, null));
        }
        int[] now = {0};
        Discharges.Probe probe = new Discharges.Probe() {
            @Override public ArcMedium.Path path(double ax, double ay, double az, double bx, double by, double bz) {
                return ArcMedium.Path.air(Math.hypot(ax - bx, ay - by)).withAirScale(airScale(ax, ay, az, bx, by, bz));
            }
            @Override public boolean solid(double x, double y, double z) { return false; }
            @Override public double airScale(double ax, double ay, double az, double bx, double by, double bz) {
                return now[0] < candleWindows && (ay + by) / 2 < 0.12 ? 0.1 : 1;
            }
            @Override public double minAirScale() { return now[0] < candleWindows ? 0.1 : 1; }
        };
        Discharges d = new Discharges();
        double[] warm = null;
        double[] amps = new double[2];
        Random rnd = new Random(3);
        int strikes = 0;
        double top = 0, burning = 0;
        for (int k = 1; k <= 100; k++) {
            now[0] = k;
            Circuit c = new Circuit(3);
            c.addComponent(new Component.VoltageSource(3, 0, Waveform.sine(230, 50)));
            int in = 3;
            int p = c.addComponent(new Component.WindingBranch(in, 0, 1.5, 5, 7, amps[0], 0.998));
            int s1 = c.newInternalNode();
            int s = c.addComponent(new Component.WindingBranch(s1, 2, 2000, 5 * 65 * 65, 7, amps[1], 0.998));
            c.add(new Component.Resistor(s1, 1, 5e5));
            c.tieIslands(1e7);
            Map<Integer, Integer> at = new HashMap<>();
            for (Discharges.Arc a : d.arcs()) at.put(a.id, c.addComponent(a.gap().withNodes(a.nodeA, a.nodeB)));
            Circuit.Solution sol = c.solveTransient(k * 0.2, 0.2, 50, warm);
            assertTrue(sol.isValid());
            warm = sol.finalUnknowns();
            amps[0] = sol.componentFinalState(p);
            amps[1] = sol.componentFinalState(s);
            Map<Integer, double[]> m = new HashMap<>();
            for (var e : at.entrySet()) {
                Circuit.GapStats g = sol.gapStats(e.getValue());
                double[] r = new double[Discharges.M_LEN];
                r[Discharges.M_RMS] = sol.componentCurrentRms(e.getValue());
                r[Discharges.M_PEAK] = g.peakAmps();
                r[Discharges.M_FIRES] = g.fires();
                r[Discharges.M_ON] = g.onFraction();
                r[Discharges.M_ENERGY] = g.energyJ();
                r[Discharges.M_MAX_PULSE] = g.maxPulseJ();
                r[Discharges.M_ON_END] = g.onAtEnd() ? 1 : 0;
                r[Discharges.M_SECONDS] = g.seconds();
                m.put(e.getKey(), r);
            }
            d.driveHz = 50;
            var res = d.step(cells, q -> (int) q, (a, b) -> Math.abs(sol.voltagePeak(a, b)), m, Discharges.Air.STANDARD, probe, 0.2, rnd);
            strikes += res.sparks().size();
            for (Discharges.Arc a : d.arcs()) if (a.kind == Discharges.Kind.ARC) {
                top = Math.max(top, Math.min(a.path[0][1], a.path[a.path.length - 1][1]));
                if (a.age > 0) burning = Math.max(burning, sol.voltagePeak(1, 2));
            }
        }
        return new Run(strikes, top, burning);
    }

    @Test
    void coldAirHolds() { assertTrue(run(0).strikes == 0); }

    @Test
    void theCandleLightsItAndTheArcClimbs() {
        Run r = run(1000);
        assertTrue(r.strikes >= 1 && r.strikes < 50 && r.top > 0.3 && r.peakBurning < 6000, r.toString());
    }

    @Test
    void withTheCandleTakenAwayItGoesToTheTop() {
        Run r = run(3);
        assertTrue(r.top > 1.2, r.toString());
    }
}

package com.electrifiedded.archaiclib.haev.api.ree.arc;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The discharge life cycle against a lumped source model (Thevenin EMF + internal resistance, solved
 * in closed form instead of the full MNA): breakdown thresholds, a Jacob's ladder climbing its horns,
 * stretching, breaking and restriking at the bottom, a voltage multiplier that can only spark, a
 * stiff source that holds a power arc, and paths through water and wood.
 */
class DischargesTest {

    private static final double DT = 0.2;

    /** Two bare rails meeting near the bottom in a V (the classic ladder), sampled every 1/32 m. */
    static List<Discharges.Exposed> ladder(double height, double bottomGap, double topGap) {
        List<Discharges.Exposed> out = new ArrayList<>();
        int n = (int) Math.ceil(height * 32);
        for (int side = 0; side < 2; side++) {
            for (int k = 0; k <= n; k++) {
                double y = height * k / n;
                double half = (bottomGap + (topGap - bottomGap) * (y / height)) / 2 + ArcPhysics.ELECTRODE_RADIUS;
                double x = side == 0 ? -half : half;
                out.add(new Discharges.Exposed(side * 10000L + k, side + 1, 100 + side, x, y, 0, side + 1, null));
            }
        }
        return out;
    }

    /** A rigid AC source (peak EMF, internal ohms) between nodes 1 and 2, with whatever arcs exist. */
    record Run(int strikes, int breaks, int restrikes, double maxRootY, double maxLength, int sparks, double maxAmps) {}

    static Run simulate(List<Discharges.Exposed> cells, double emfPeak, double rSource, int windows, long seed,
                        Discharges.Probe probe) {
        Discharges d = new Discharges();
        Random rnd = new Random(seed);
        Map<Integer, double[]> currents = new HashMap<>();
        int strikes = 0, breaks = 0, restrikes = 0, sparks = 0;
        double maxY = 0, maxLen = 0, maxAmps = 0;
        double vAcross = emfPeak;
        for (int w = 0; w < windows; w++) {
            final double v = vAcross;
            Discharges.Result r = d.step(cells, k -> k == Discharges.EARTH ? 0 : (int) k, (a, b) -> a == b ? 0 : v,
                    currents, Discharges.Air.STANDARD, probe, DT, rnd);
            for (Discharges.Arc a : r.started()) { if (a.age == 0 && a.generation > 0) restrikes++; else strikes++; }
            breaks += r.ended().size();
            sparks += r.sparks().size();
            // Next window: solve the source against the arc links (sine source: RMS = peak/√2).
            currents.clear();
            vAcross = emfPeak;
            for (Discharges.Link l : d.links()) {
                double i = emfPeak / Math.sqrt(2) / (rSource + l.ohms());
                currents.put(l.arcId(), new double[]{i, i * Math.sqrt(2)});
                vAcross = i * Math.sqrt(2) * l.ohms();
                maxAmps = Math.max(maxAmps, i);
            }
            for (Discharges.Arc a : d.arcs()) {
                if (a.kind != Discharges.Kind.ARC) continue;
                maxY = Math.max(maxY, Math.min(a.path[0][1], a.path[a.path.length - 1][1]));
                maxLen = Math.max(maxLen, a.lengthM);
            }
        }
        return new Run(strikes, breaks, restrikes, maxY, maxLen, sparks, maxAmps);
    }

    @Test
    void ladderStrikesAtTheBottomClimbsAndCycles() {
        // 15 kV / 30 mA neon-sign transformer on 2 m horns, 3 mm apart at the bottom, 0.5 m at the top.
        double emf = 15_000 * Math.sqrt(2), rs = 15_000 / 0.03;
        Run r = simulate(ladder(2.0, 0.003, 0.5), emf, rs, 300, 1, Discharges.Probe.AIR);
        assertTrue(r.strikes() + r.restrikes() >= 3, "the ladder keeps re-striking: " + r);
        assertTrue(r.maxRootY() > 0.5, "roots climb the horns: " + r);
        assertTrue(r.maxLength() > 0.15, "the arc stretches as it climbs: " + r);
        assertTrue(r.breaks() + r.restrikes() >= 2, "stretched arcs break or restrike low: " + r);
        assertTrue(r.maxAmps() < 0.05, "current-limited by the transformer: " + r);
    }

    @Test
    void ladderNeverStrikesBelowBreakdown() {
        // 3 kV cannot break a 3 mm gap (~12 kV): nothing happens.
        Run r = simulate(ladder(1.0, 0.003, 0.3), 3000 * Math.sqrt(2), 1e5, 50, 2, Discharges.Probe.AIR);
        assertEquals(0, r.strikes());
        assertEquals(0, r.sparks());
    }

    @Test
    void multiplierOnlySparks() {
        // A 300 kV multiplier: enormous internal resistance, it dumps its capacitors and recovers.
        List<Discharges.Exposed> gap = new ArrayList<>();
        gap.add(new Discharges.Exposed(1, 1, 0, 0, 0, 1, null));
        gap.add(new Discharges.Exposed(2, 2, 0.12, 0, 0, 2, null));
        Discharges d = new Discharges();
        Random rnd = new Random(3);
        int sparks = 0, arcs = 0;
        Map<Integer, double[]> cur = new HashMap<>();
        double v = 300e3;
        for (int w = 0; w < 30; w++) {
            final double vv = v;
            Discharges.Result r = d.step(gap, k -> (int) k, (a, b) -> a == b ? 0 : vv, cur, Discharges.Air.STANDARD,
                    Discharges.Probe.AIR, DT, rnd);
            sparks += r.sparks().size();
            for (Discharges.Arc a : d.arcs()) if (a.kind == Discharges.Kind.ARC) arcs++;
            cur.clear();
            // The link drains the stack in one step: a big spike, tiny average (crest factor ≫ 5).
            for (Discharges.Link l : d.links()) cur.put(l.arcId(), new double[]{0.02, 1.5});
            v = d.links().isEmpty() ? 300e3 : 2e3;
        }
        assertTrue(sparks >= 8, "repeated sparks: " + sparks);
        assertEquals(0, arcs, "a capacitor dump never becomes a sustained arc");
    }

    @Test
    void stiffSourceHoldsAPowerArc() {
        // 10 kV with 20 Ω behind it across a 3 mm gap: a fat, sustained power arc.
        List<Discharges.Exposed> gap = new ArrayList<>();
        gap.add(new Discharges.Exposed(1, 1, 0, 0, 0, 1, null));
        gap.add(new Discharges.Exposed(2, 2, 0.003 + 2 * ArcPhysics.ELECTRODE_RADIUS, 0, 0, 2, null));
        Run r = simulate(gap, 10_000 * Math.sqrt(2), 20, 20, 4, Discharges.Probe.AIR);
        assertTrue(r.maxAmps() > 50, "hundreds of amps: " + r);
        assertTrue(r.maxLength() > 0.01, "the channel bows upward: " + r);
    }

    @Test
    void touchingConductorsWeld() {
        List<Discharges.Exposed> touch = new ArrayList<>();
        touch.add(new Discharges.Exposed(1, 1, 0, 0, 0, 1, null));
        touch.add(new Discharges.Exposed(2, 2, 0.005, 0, 0, 2, null));
        Discharges d = new Discharges();
        d.step(touch, k -> (int) k, (a, b) -> 230, Map.of(), Discharges.Air.STANDARD, Discharges.Probe.AIR, DT, new Random(5));
        assertEquals(1, d.arcs().size());
        assertEquals(Discharges.Kind.CONTACT, d.arcs().iterator().next().kind);
        assertTrue(d.links().get(0).ohms() < 0.01);
    }

    @Test
    void waterConductsWoodHoldsOff() {
        Discharges.Air air = Discharges.Air.STANDARD;
        // 10 cm through water: no breakdown needed, a few hundred ohms of ionic path.
        ArcMedium.Path water = new ArcMedium.Path(0.0, 0, ArcMedium.pathOhms(ArcMedium.WATER, 0.1, true), false, false);
        assertTrue(ArcMedium.breakdown(water, air) < 1);
        assertTrue(water.ohms() > 100 && water.ohms() < 1e4, "water path " + water.ohms());
        // 5 cm of air + 5 cm of dry wood vs 5 cm of air + 5 cm of rain-soaked wood.
        ArcMedium.Path dry = new ArcMedium.Path(0.05, ArcMedium.holdOff(ArcMedium.WOOD, 0.05, false), 0, false, true);
        ArcMedium.Path wet = new ArcMedium.Path(0.05, 0, ArcMedium.pathOhms(ArcMedium.WOOD, 0.05, true), false, true);
        double airOnly = ArcMedium.breakdown(ArcMedium.Path.air(0.05), air);
        assertTrue(ArcMedium.breakdown(dry, air) > 3 * airOnly, "dry wood holds off");
        assertEquals(airOnly, ArcMedium.breakdown(wet, air), 1, "wet wood conducts");
        // Charred wood conducts like a resistor.
        assertTrue(ArcMedium.CARBON.conductive(false));
        assertFalse(ArcMedium.STONE.conductive(false));
    }

    @Test
    void arcToWaterSurfaceThroughProbe() {
        // A bare point 5 cm above a pond: the earth candidate is the water; with 60 kV it strikes.
        ArcMedium.Path p = ArcMedium.Path.air(0.05);
        Discharges.Earth pond = new Discharges.Earth(0, -0.05, 0, p, ArcMedium.earthOhms(ArcMedium.WATER, true, 0.02));
        List<Discharges.Exposed> cells = List.of(new Discharges.Exposed(1, 1, 0, 0, 0, 1, pond));
        Discharges d = new Discharges();
        Discharges.Result r = d.step(cells, k -> k == Discharges.EARTH ? 0 : 1, (a, b) -> a == b ? 0 : 100e3,
                Map.of(), Discharges.Air.STANDARD, Discharges.Probe.AIR, DT, new Random(6));
        assertEquals(1, r.sparks().size());
        assertTrue(r.sparks().get(0).toEarth());
        assertTrue(d.links().get(0).ohms() > pond.ohms(), "link includes the water's spreading resistance");
    }
}

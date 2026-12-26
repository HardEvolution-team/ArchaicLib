package com.electrifiedded.archaiclib.haev.api.ree.arc;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The air around apparatus: ozone life cycle, the rising plume, and breakdown through a flame. */
class AirFieldTest {

    @Test
    void ozoneFromSparksDecaysOverMinutes() {
        AirField f = new AirField();
        f.addDischargeEnergy(0.1, 0.1, 0.1, 100); // 100 J of sparks
        double c0 = f.ozoneAt(0.1, 0.1, 0.1);
        // 50 g/kWh · 100 J ≈ 1.4 mg in 0.125 m³ ≈ 5.6 ppm
        assertEquals(5.6, c0, 0.5);
        for (int i = 0; i < 600; i++) f.step(0.2); // 2 minutes
        double total = f.totalOzone();
        // Mass decays with tau = 240 s (diffusion only spreads it): e^-0.5 of the start.
        assertEquals(c0 * Math.exp(-120 / AirField.OZONE_TAU_S), total, c0 * 0.08);
        assertTrue(f.ozoneAt(0.1, 0.1, 0.1) < c0 * 0.6, "it spread out");
    }

    @Test
    void hotGasRisesAndCools() {
        AirField f = new AirField();
        f.addHeat(0.2, 0.2, 0.2, 150 * 200); // +200 K in one cell
        for (int i = 0; i < 5; i++) f.step(0.2);
        assertTrue(f.heatAt(0.2, 0.2 + AirField.CELL_M, 0.2) > 5, "plume above");
        assertTrue(f.heatAt(0.2, 0.2 - AirField.CELL_M, 0.2) < f.heatAt(0.2, 0.2 + AirField.CELL_M, 0.2),
                "more goes up than down");
        for (int i = 0; i < 400; i++) f.step(0.2);
        assertTrue(f.isEmpty(), "gone after 80 s: " + f.size());
    }

    @Test
    void heatDestroysOzone() {
        AirField f = new AirField();
        f.addDischargeEnergy(0, 0, 0, 100);
        f.hold(0, 0, 0, 800, 3);
        f.step(0.2);
        assertTrue(f.totalOzone() < 0.05 * 5.6, "ozone in an arc column " + f.totalOzone());
    }

    @Test
    void flameAndPlumeLowerTheBreakdownField() {
        double flame = AirField.breakdownFactor(1500, 4, 20);
        assertTrue(flame < 0.15 && flame > 0.05, "flame " + flame);
        double plume = AirField.breakdownFactor(70, 1.5, 20);
        assertTrue(plume < 0.65 && plume > 0.4, "plume " + plume);
        assertEquals(1.0, AirField.breakdownFactor(0, 0, 20), 1e-12);
        // Paschen floor: no gap ever breaks below ~330 V, flame or not.
        ArcMedium.Path p = ArcMedium.Path.air(1e-4).withAirScale(0.05);
        assertTrue(ArcMedium.breakdown(p, Discharges.Air.STANDARD) >= ArcPhysics.paschenMinimum() - 1e-9);
    }

    /** Two bare points 4 cm apart at 15 kV: air holds; the same gap with a candle plume in it flashes over. */
    @Test
    void candleUnderTheGapTriggersTheSpark() {
        List<Discharges.Exposed> cells = List.of(
                new Discharges.Exposed(1, 1, 0.23 - ArcPhysics.ELECTRODE_RADIUS, 0.6, 0.25, 1, null),
                new Discharges.Exposed(2, 2, 0.27 + ArcPhysics.ELECTRODE_RADIUS, 0.6, 0.25, 2, null));
        assertEquals(0, strikes(cells, Discharges.Probe.AIR), "15 kV cannot jump 4 cm of air");

        AirField f = new AirField();
        f.hold(0.25, 0.6, 0.25, 300, 6); // a flame filling the gap
        Discharges.Probe flame = new Discharges.Probe() {
            @Override public ArcMedium.Path path(double ax, double ay, double az, double bx, double by, double bz) {
                double len = Math.sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by) + (az - bz) * (az - bz));
                return ArcMedium.Path.air(len).withAirScale(f.pathFactor(ax, ay, az, bx, by, bz, 20));
            }
            @Override public boolean solid(double x, double y, double z) { return false; }
            @Override public double minAirScale() { return f.minFactor(); }
        };
        assertEquals(1, strikes(cells, flame), "through the plume it flashes over");
    }

    private static int strikes(List<Discharges.Exposed> cells, Discharges.Probe probe) {
        Discharges d = new Discharges();
        Discharges.Result r = d.step(cells, k -> (int) k, (a, b) -> a == b ? 0 : 15000, new HashMap<>(),
                Discharges.Air.STANDARD, probe, 0.2, new Random(1));
        return r.sparks().size();
    }
}

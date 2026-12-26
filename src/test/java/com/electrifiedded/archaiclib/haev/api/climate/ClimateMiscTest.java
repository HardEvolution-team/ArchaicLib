package com.electrifiedded.archaiclib.haev.api.climate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Crop curve, calibration table, and a tick-budget benchmark of the hot paths. */
class ClimateMiscTest {

    @Test
    void cropFactorIsZeroOutsideAndBoostedInsideOptimum() {
        ClimateConfig.WorldFx c = new ClimateConfig.WorldFx();
        assertEquals(0, ClimateModel.cropFactor(c.cropMinGrowth - 1, c));
        assertEquals(0, ClimateModel.cropFactor(c.cropMaxGrowth + 1, c));
        assertEquals(c.cropBoost, ClimateModel.cropFactor((c.cropOptimumLow + c.cropOptimumHigh) / 2, c), 1e-9);
        double ramp = ClimateModel.cropFactor((c.cropMinGrowth + c.cropOptimumLow) / 2, c);
        assertTrue(ramp > 0 && ramp < c.cropBoost);
    }

    @Test
    void defaultCalibrationHitsTheSpecPoints() {
        Calibration cal = Calibration.parse(new ClimateConfig.Environment().calibration);
        assertEquals(0, cal.apply(0.15), 0.01);
        assertEquals(15, cal.apply(0.8), 0.01);
        assertEquals(35, cal.apply(2.0), 0.01);
    }

    @Test
    void roomScanAndBodyStepFitTheTickBudget() {
        // 25³ snapshot with a 10×4×10 stone room in the middle.
        int n = 25;
        RoomScanner.Snapshot s = new RoomScanner.Snapshot(0, 0, 0, n, n, n);
        double g = RoomModel.faceConductance(1.7, 1, 1, 8, 25);
        for (int x = 0; x < n; x++) for (int y = 0; y < n; y++) for (int z = 0; z < n; z++) {
            boolean inside = x >= 7 && x <= 16 && y >= 10 && y <= 13 && z >= 7 && z <= 16;
            s.set(x, y, z, inside ? RoomScanner.Kind.PASSABLE : RoomScanner.Kind.WALL, inside ? 0 : g, 0, false);
        }
        long t0 = System.nanoTime();
        RoomScanner.Result r = null;
        for (int i = 0; i < 200; i++) r = RoomScanner.scan(s, 10, 11, 10, 600, 180, 60000, 0);
        double scanMs = (System.nanoTime() - t0) / 1e6 / 200;
        assertTrue(r.enclosed());
        assertEquals(400, r.volume());

        ClimateConfig.Body p = new ClimateConfig.Body();
        BodyModel.State st = new BodyModel.State();
        BodyModel.Environment env = new BodyModel.Environment(-10, 3, 0.6, false, false, 0, 0, 100);
        t0 = System.nanoTime();
        for (int i = 0; i < 2000; i++) BodyModel.step(st, env, new BodyModel.Clothing(1, 0.5, 1), p, 1, p.substeps);
        double bodyMs = (System.nanoTime() - t0) / 1e6 / 2000;
        System.out.printf("room scan %.3f ms, body step %.4f ms%n", scanMs, bodyMs);
        assertTrue(scanMs < 5, "scan " + scanMs);
        assertTrue(bodyMs < 0.5, "body " + bodyMs);
    }
}

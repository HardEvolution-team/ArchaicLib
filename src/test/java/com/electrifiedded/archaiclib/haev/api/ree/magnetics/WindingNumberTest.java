package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the pure winding-number counter — the geometric heart of "a coil is just wire that wraps a
 * rod". Verifies that a synthetic helix around an axis counts its turns, direction shows as sign, and
 * a straight run alongside the axis counts ~zero.
 */
class WindingNumberTest {

    /** A helix of {@code turns} turns around the Z axis, radius r, sampled finely. */
    private static List<WindingNumber.Point> helix(double turns, double r, int samples, boolean clockwise) {
        List<WindingNumber.Point> pts = new ArrayList<>();
        for (int i = 0; i <= samples; i++) {
            double frac = (double) i / samples;
            double ang = 2 * Math.PI * turns * frac * (clockwise ? -1 : 1);
            double z = frac * turns * 4; // advance along the axis so it's a real helix
            pts.add(new WindingNumber.Point(r * Math.cos(ang), r * Math.sin(ang), z));
        }
        return pts;
    }

    @Test
    void countsWholeTurns() {
        double n = WindingNumber.compute(helix(5, 3, 400, false), 0, 0, 0, 0, 0, 1);
        assertEquals(5.0, n, 0.05, "a 5-turn helix around the Z axis counts ~5 turns");
    }

    @Test
    void directionIsSigned() {
        double cw = WindingNumber.compute(helix(3, 3, 400, true), 0, 0, 0, 0, 0, 1);
        double ccw = WindingNumber.compute(helix(3, 3, 400, false), 0, 0, 0, 0, 0, 1);
        assertTrue(cw < 0, "clockwise wrap is negative");
        assertTrue(ccw > 0, "counter-clockwise wrap is positive");
        assertEquals(-cw, ccw, 0.05, "opposite handedness, equal magnitude");
    }

    @Test
    void fractionalWrapIsFractional() {
        double n = WindingNumber.compute(helix(0.5, 3, 200, false), 0, 0, 0, 0, 0, 1);
        assertEquals(0.5, n, 0.03, "a half wrap counts ~0.5 turns");
    }

    @Test
    void straightRunAlongAxisCountsZero() {
        // A line parallel to the axis, offset sideways — never circulates.
        List<WindingNumber.Point> line = new ArrayList<>();
        for (int i = 0; i <= 50; i++) line.add(new WindingNumber.Point(3, 0, i));
        double n = WindingNumber.compute(line, 0, 0, 0, 0, 0, 1);
        assertEquals(0.0, n, 1e-6, "a straight parallel run has no winding");
    }
}

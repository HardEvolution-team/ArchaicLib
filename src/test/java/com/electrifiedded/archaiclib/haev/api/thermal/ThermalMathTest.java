package com.electrifiedded.archaiclib.haev.api.thermal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests the pure cooling physics: relaxes toward ambient, faster material relaxes faster, mixing. */
class ThermalMathTest {

    @Test
    void easesTowardAmbientAndNeverOvershoots() {
        double t = 100;
        double ambient = 20;
        for (int i = 0; i < 500; i++) t = ThermalMath.step(t, ambient, ThermalProperties.MEDIUM, 1);
        assertEquals(20, t, 0.5, "converges to ambient");
        assertTrue(t >= ambient, "cooling never undershoots ambient from above");
    }

    @Test
    void fasterMaterialReachesAmbientSooner() {
        double fast = ThermalMath.step(100, 0, ThermalProperties.FAST, 10);
        double slow = ThermalMath.step(100, 0, ThermalProperties.SLOW, 10);
        assertTrue(fast < slow, "fast material cools more in the same time (" + fast + " < " + slow + ")");
    }

    @Test
    void largeDtStaysStable() {
        // A long jump (an amortized sweep) should land near ambient, not oscillate or blow up.
        double t = ThermalMath.step(500, 25, ThermalProperties.MEDIUM, 400);
        assertEquals(25, t, 1.0, "a big dt still lands at ambient");
    }

    @Test
    void warmsUpTowardHotAmbient() {
        double t = ThermalMath.step(15, 1200, ThermalProperties.FAST, 5);
        assertTrue(t > 15, "a cold item near lava warms up (" + t + ")");
    }

    @Test
    void mixIsCountWeighted() {
        assertEquals(30, ThermalMath.mix(20, 1, 32, 5), 1e-9); // (20 + 160)/6 = 30
        assertEquals(25, ThermalMath.mix(20, 1, 30, 1), 1e-9);
    }

    @Test
    void settledWithinEpsilon() {
        assertTrue(ThermalMath.isSettled(20.05, 20.0));
        assertTrue(!ThermalMath.isSettled(25.0, 20.0));
    }
}

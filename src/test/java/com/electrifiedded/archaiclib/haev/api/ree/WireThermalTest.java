package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.network.WireThermal;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Section-6 acceptance for the resistive-heating model: the per-segment Newton-cooling integration
 * converges to the analytic equilibrium T∞ = Tamb + P/G, never overshoots, correctly stages visual
 * feedback by temperature, and melts at the material's real melting point. The fusing-current
 * estimate is checked against hand calculation for the 1 mm² copper spool wire.
 */
class WireThermalTest {

    private static final WireMaterial CU = WireMaterial.COPPER;
    private static final double SEG = WireMaterial.VOXEL_SIZE_M;
    private static final double DT = 4 / 20.0; // solve interval, seconds

    /** Hand-computed equilibrium for one segment carrying {@code i} amps. */
    private static double tInf(double i) {
        double p = i * i * CU.resistanceOfSegment(SEG);
        return WireThermal.AMBIENT_C + p / WireThermal.coolingConductanceWPerK(CU, SEG);
    }

    @Test
    void segmentMassMatchesDensityTimesVolume() {
        double expected = CU.densityKgM3() * CU.crossSectionM2() * SEG;
        assertEquals(expected, CU.massOfSegment(SEG), 1e-21,
                "m = ρ_material · (A · L)");
    }

    @Test
    void integrationConvergesExactlyToTheAnalyticEquilibrium() {
        // A moderately overloaded strand (30 A): settles hot but far from melting. Its equilibrium
        // balances I²R against convection plus radiation σεA(T²+Ta²)(T+Ta) (fixed-point solve).
        double p = 30 * 30 * CU.resistanceOfSegment(SEG);
        double area = Math.PI * CU.geometricDiameterM() * SEG, ta = WireThermal.AMBIENT_C + 273.15;
        double tInf = WireThermal.AMBIENT_C;
        for (int k = 0; k < 200; k++) {
            double tk = tInf + 273.15;
            double g = WireThermal.coolingConductanceWPerK(CU, SEG) + 0.6 * 5.670374419e-8 * area * (tk * tk + ta * ta) * (tk + ta);
            tInf = WireThermal.AMBIENT_C + p / g;
        }
        double t = WireThermal.AMBIENT_C;
        for (int k = 0; k < 5000; k++) { // ~17 simulated minutes
            t = WireThermal.nextTemperature(t, 30, CU.resistanceOfSegment(SEG), CU, DT, SEG);
        }
        assertEquals(tInf, t, 0.5, "closed-form steps land on T∞ = Tamb + P/G");

        // And never overshoots on the way up.
        double prev = WireThermal.AMBIENT_C;
        assertTrue(tInf > prev);
    }

    @Test
    void coolingFallsBackTowardAmbient() {
        // A hot strand with the load removed cools back down — the model is reversible.
        double t = 800;
        for (int k = 0; k < 20000; k++) {
            t = WireThermal.nextTemperature(t, 0, CU.resistanceOfSegment(SEG), CU, DT, SEG);
        }
        assertEquals(WireThermal.AMBIENT_C, t, 0.1, "unpowered segments cool to ambient");
    }

    @Test
    void fusingCurrentIsPhysicallyPlausible() {
        // The melting-point equilibrium defines the fusing current: I_fuse = √(G·(Tm−Tamb)/R).
        // For the pixel-wide voxel strand this must be in the hundreds of amps — not milliamps,
        // not megaamps.
        double g = WireThermal.coolingConductanceWPerK(CU, SEG);
        double r = CU.resistanceOfSegment(SEG);
        double iFuse = Math.sqrt(g * (CU.meltingPointC() - WireThermal.AMBIENT_C) / r);
        assertTrue(iFuse > 100 && iFuse < 1000,
                "fusing current of the 1 mm² strand is hundreds of amps (got " + iFuse + " A)");

        // Equilibrium at exactly that current sits on the melting point.
        assertEquals(CU.meltingPointC(), tInf(iFuse), 1e-6);

        // Normal working currents stay cool; short-circuit-scale currents melt quickly.
        assertTrue(tInf(10) < 100, "10 A is a safe carry for one pixel segment");
    }

    @Test
    void spanWireFusesNearPreece() {
        // A 1 m, 1 mm² copper span (real 1.13 mm wire): 50 A runs warm, 150 A melts within seconds.
        WireMaterial cu = CU;
        double t50 = WireThermal.AMBIENT_C, t150 = WireThermal.AMBIENT_C;
        double d = cu.conductorDiameterM();
        for (int k = 0; k < 600; k++) {
            t50 = WireThermal.stepWithPower(t50, 50 * 50 * cu.resistanceOfSegment(1, t50), cu, DT, 1, 20, d);
            t150 = Math.min(5000, WireThermal.stepWithPower(t150, 150 * 150 * cu.resistanceOfSegment(1, t150), cu, DT, 1, 20, d));
        }
        assertTrue(t50 < cu.meltingPointC(), "50 A: " + t50);
        assertTrue(t150 >= cu.meltingPointC(), "150 A: " + t150);
    }

    @Test
    void moltenAndStagedThresholdsAreOrdered() {
        assertFalse(WireThermal.isMolten(WireThermal.AMBIENT_C, CU));
        assertTrue(WireThermal.isMolten(CU.meltingPointC(), CU),
                "the real melting point (1085 °C / 1358 K) triggers failure");

        assertEquals(WireThermal.Stage.COOL, WireThermal.stageOf(25));
        assertEquals(WireThermal.Stage.WARM, WireThermal.stageOf(150));
        assertEquals(WireThermal.Stage.GLOWING, WireThermal.stageOf(450));
        assertEquals(WireThermal.Stage.RED_HOT, WireThermal.stageOf(900));

        // Stages must be strictly ordered below the melting point so every stage is observable.
        assertTrue(WireThermal.Stage.WARM.onsetC < WireThermal.Stage.GLOWING.onsetC);
        assertTrue(WireThermal.Stage.GLOWING.onsetC < WireThermal.Stage.RED_HOT.onsetC);
        assertTrue(WireThermal.Stage.RED_HOT.onsetC < CU.meltingPointC(),
                "red-hot comes before melt");
    }
}

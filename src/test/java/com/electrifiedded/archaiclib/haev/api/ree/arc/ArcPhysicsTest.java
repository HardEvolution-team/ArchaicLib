package com.electrifiedded.archaiclib.haev.api.ree.arc;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Discharge physics against textbook values. */
class ArcPhysicsTest {

    @Test
    void paschenMatchesAirAtStp() {
        double v1cm = ArcPhysics.airBreakdown(0.01, ArcPhysics.P0, 20, 11);
        double v1mm = ArcPhysics.airBreakdown(0.001, ArcPhysics.P0, 20, 11);
        assertTrue(v1cm > 25e3 && v1cm < 40e3, "1 cm: " + v1cm);
        assertTrue(v1mm > 3e3 && v1mm < 6.5e3, "1 mm: " + v1mm);
        double min = ArcPhysics.paschenMinimum();
        assertTrue(min > 250 && min < 450, "Paschen minimum " + min);
    }

    @Test
    void thinAirAndHeatLowerBreakdown() {
        double sea = ArcPhysics.airBreakdown(0.01, ArcPhysics.P0, 20, 11);
        double mountain = ArcPhysics.airBreakdown(0.01, ArcPhysics.pressureAt(3000), 20, 11);
        double hot = ArcPhysics.airBreakdown(0.01, ArcPhysics.P0, 300, 11);
        assertTrue(mountain < sea && hot < sea);
    }

    @Test
    void longGapsUseLeaderField() {
        double v = ArcPhysics.airBreakdown(2.0, ArcPhysics.P0, 20, 11);
        assertTrue(v > 0.8e6 && v < 3e6, "2 m: " + v);
    }

    @Test
    void rodGapsBreakDownEarlierThanUniform() {
        double plane = ArcPhysics.airBreakdown(0.05, ArcPhysics.P0, 20, 11);
        double rod = ArcPhysics.rodGapBreakdown(0.05, 0.0005, ArcPhysics.P0, 20, 11);
        assertTrue(rod < plane && rod >= ArcPhysics.paschenMinimum());
    }

    @Test
    void peekOnsetForThinWire() {
        // 1 mm radius conductor 1 m from return: corona onset ~ tens of kV.
        double v = ArcPhysics.coronaOnset(0.001, 1.0, 1.0);
        assertTrue(v > 20e3 && v < 60e3, "onset " + v);
    }

    @Test
    void ayrtonArcHasNegativeResistanceAndNeedsSupply() {
        double v1 = ArcPhysics.arcVoltage(0.01, 1), v10 = ArcPhysics.arcVoltage(0.01, 10);
        assertTrue(v10 < v1, "falling characteristic");
        assertTrue(ArcPhysics.sustainVoltage(0.01, 10) > ArcPhysics.sustainVoltage(0.001, 10));
        assertTrue(ArcPhysics.arcResistance(0.01, 10) > 0);
    }

    @Test
    void seaWaterConductsThousandTimesBetter() {
        double fresh = ArcPhysics.waterSpreadingResistance(ArcPhysics.waterConductivity(false, 25), 0.03);
        double sea = ArcPhysics.waterSpreadingResistance(ArcPhysics.waterConductivity(true, 25), 0.03);
        assertEquals(1000, fresh / sea, 1);
    }

    @Test
    void shockThresholds() {
        assertEquals(0, ArcPhysics.shockDamage(ArcPhysics.bodyCurrent(12, false, false), 0.2));
        assertTrue(ArcPhysics.shockDamage(ArcPhysics.bodyCurrent(230, false, false), 0.2) > 2);
        assertTrue(ArcPhysics.bodyCurrent(230, false, true) > ArcPhysics.bodyCurrent(230, false, false));
    }

    @Test
    void resistivityRisesWithTemperature() {
        WireMaterial cu = WireMaterial.COPPER;
        assertEquals(cu.resistivityOhmM(), cu.resistivityAt(20), 1e-20);
        assertEquals(1.393, cu.resistivityAt(120) / cu.resistivityOhmM(), 0.001);
        assertTrue(WireMaterial.NICHROME.resistivityOhmM() / cu.resistivityOhmM() > 50);
        assertSame(WireMaterial.TUNGSTEN, WireMaterial.byIndex(WireMaterial.TUNGSTEN.index()));
    }
}

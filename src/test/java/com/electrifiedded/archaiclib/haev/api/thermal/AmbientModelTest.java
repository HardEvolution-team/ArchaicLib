package com.electrifiedded.archaiclib.haev.api.thermal;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the pure ambient model: the headline scenarios the feature promises — sea water reads
 * ~12–15 °C even under a warm sky, a spot next to lava reads hot, a snow biome reads cold.
 */
class AmbientModelTest {

    /** Plains-ish biome temp (~0.8) so the surface base is mild. */
    private static final double PLAINS = 0.8;

    @Test
    void seaWaterIsCoolEvenUnderSun() {
        AmbientModel.Sample s = new AmbientModel.Sample(
                PLAINS, /*sky*/ true, /*day*/ true, /*water*/ true, /*lava*/ false, List.of());
        double t = AmbientModel.ambient(s);
        assertTrue(t >= 10 && t <= 16, "sunlit sea water sits ~12–15 °C, got " + t);
    }

    @Test
    void nextToLavaIsHot() {
        // A lava pool a block away: strong hot source.
        AmbientModel.Source lava = AmbientModel.pointSource(AmbientModel.LAVA_TEMP, 4.0, 1.0);
        AmbientModel.Sample s = new AmbientModel.Sample(
                PLAINS, true, true, false, false, List.of(lava));
        double t = AmbientModel.ambient(s);
        assertTrue(t > 100, "a block from lava should be very hot, got " + t);
    }

    @Test
    void submergedInLavaIsLavaTemperature() {
        AmbientModel.Sample s = new AmbientModel.Sample(
                PLAINS, false, false, false, true, List.of());
        assertEquals(AmbientModel.LAVA_TEMP, AmbientModel.ambient(s), 1e-9);
    }

    @Test
    void snowBiomeIsSubZero() {
        AmbientModel.Sample s = new AmbientModel.Sample(
                0.0, true, true, false, false, List.of());
        double t = AmbientModel.ambient(s);
        assertTrue(t < 0, "a snow biome (biome temp 0) should be sub-zero, got " + t);
    }

    @Test
    void noSourcesReturnsExactlyTheBase() {
        AmbientModel.Sample s = new AmbientModel.Sample(
                PLAINS, false, false, false, false, List.of());
        assertEquals(AmbientModel.biomeToC(PLAINS), AmbientModel.ambient(s), 1e-9);
    }

    @Test
    void iceSourceCoolsTheSpot() {
        double baseline = AmbientModel.ambient(new AmbientModel.Sample(
                2.0, true, true, false, false, List.of())); // hot desert
        AmbientModel.Source ice = AmbientModel.pointSource(-5.0, 3.0, 1.0);
        double cooled = AmbientModel.ambient(new AmbientModel.Sample(
                2.0, true, true, false, false, List.of(ice)));
        assertTrue(cooled < baseline, "an ice source should cool the spot (" + cooled + " < " + baseline + ")");
    }
}

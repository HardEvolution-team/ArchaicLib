package com.electrifiedded.archaiclib.haev.api.climate;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The analytic ambient model and its biome calibration. */
class ClimateModelTest {

    private static final ClimateConfig.Environment ENV = new ClimateConfig.Environment();
    private static final ClimateConfig.Seasons SEASONS = new ClimateConfig.Seasons();
    private static final Calibration CAL = Calibration.parse(ENV.calibration);

    @Test
    void calibrationMatchesTable() {
        assertEquals(0.0, CAL.apply(0.15), 1e-9, "vanilla snow threshold → 0 °C");
        assertEquals(15.0, CAL.apply(0.8), 1e-9, "plains → ~+15 °C");
        assertEquals(35.0, CAL.apply(2.0), 1e-9, "desert → ~+35 °C");
        // Monotonic between points and extrapolated outside.
        assertTrue(CAL.apply(0.4) > CAL.apply(0.3));
        assertTrue(CAL.apply(2.5) > 35);
        assertTrue(CAL.apply(-1.0) < -20);
    }

    @Test
    void calibrationParserIgnoresJunkAndSorts() {
        Calibration c = Calibration.parse(new String[]{"1=10", "junk", "0=0", "x=1", "0.5=5"});
        assertEquals(3, c.size());
        assertEquals(2.5, c.apply(0.25), 1e-9);
    }

    private static ClimateModel.Inputs at(double biomeT, double rain, long time, boolean raining,
                                          int sky, int depth, int y) {
        return new ClimateModel.Inputs(biomeT, rain, false, time, Double.NaN, raining, false,
                sky, depth, y, false, false, ClimateModel.DimensionProfile.BIOME);
    }

    @Test
    void afternoonIsWarmerThanNight() {
        double day = ClimateModel.airTemperature(at(0.8, 0.4, 8000, false, 15, 0, 70), ENV, SEASONS, CAL);
        double night = ClimateModel.airTemperature(at(0.8, 0.4, 20000, false, 15, 0, 70), ENV, SEASONS, CAL);
        assertTrue(day > night + 5, day + " vs " + night);
    }

    @Test
    void desertSwingsMoreThanJungle() {
        double dDay = ClimateModel.airTemperature(at(2.0, 0.0, 8000, false, 15, 0, 70), ENV, SEASONS, CAL);
        double dNight = ClimateModel.airTemperature(at(2.0, 0.0, 20000, false, 15, 0, 70), ENV, SEASONS, CAL);
        double jDay = ClimateModel.airTemperature(at(0.95, 0.9, 8000, false, 15, 0, 70), ENV, SEASONS, CAL);
        double jNight = ClimateModel.airTemperature(at(0.95, 0.9, 20000, false, 15, 0, 70), ENV, SEASONS, CAL);
        assertTrue(dDay - dNight > 2 * (jDay - jNight));
    }

    @Test
    void rainCoolsAndFlattensTheDay() {
        double dry = ClimateModel.airTemperature(at(0.8, 0.4, 8000, false, 15, 0, 70), ENV, SEASONS, CAL);
        double wet = ClimateModel.airTemperature(at(0.8, 0.4, 8000, true, 15, 0, 70), ENV, SEASONS, CAL);
        assertTrue(wet < dry - 3);
    }

    @Test
    void deepCaveIsStableAndCool() {
        double noon = ClimateModel.airTemperature(at(0.8, 0.4, 8000, false, 0, 40, 30), ENV, SEASONS, CAL);
        double midnight = ClimateModel.airTemperature(at(0.8, 0.4, 20000, false, 0, 40, 30), ENV, SEASONS, CAL);
        assertEquals(noon, midnight, 0.05, "no day/night deep underground");
        assertTrue(noon < CAL.apply(0.8) + 3, "cave near the biome mean: " + noon);
    }

    @Test
    void waterNeverBelowFreezingAndHasNoDiurnal() {
        ClimateModel.Inputs snowy = new ClimateModel.Inputs(0.0, 0.5, true, 20000, Double.NaN,
                false, false, 15, 0, 62, true, false, ClimateModel.DimensionProfile.BIOME);
        assertTrue(ClimateModel.airTemperature(snowy, ENV, SEASONS, CAL) >= 0.5);
    }

    @Test
    void fixedDimensionIgnoresEverything() {
        ClimateModel.DimensionProfile nether = ClimateModel.DimensionProfile.parse("fixed:45");
        ClimateModel.Inputs in = new ClimateModel.Inputs(0.0, 0, false, 0, 0.3, true, true,
                0, 50, 10, false, false, nether);
        assertEquals(45, ClimateModel.airTemperature(in, ENV, SEASONS, CAL), 1e-9);
    }

    @Test
    void seasonsPeakInMidSummer() {
        double summer = ClimateModel.seasonOffset(0.375, 10, false);
        double winter = ClimateModel.seasonOffset(0.875, 10, false);
        assertEquals(10, summer, 1e-9);
        assertEquals(-10, winter, 1e-9);
    }

    @Test
    void sourcesWarmTheAirButNeverPastTheSource() {
        HeatSources.Spec lava = HeatSources.Spec.parse("1100,0.10,1.0,0.9,1.0");
        double near = HeatSources.airWithSources(15, List.of(new HeatSources.Located(lava, 1)));
        double far = HeatSources.airWithSources(15, List.of(new HeatSources.Located(lava, 4)));
        assertTrue(near > far && far > 15);
        java.util.List<HeatSources.Located> lake = new java.util.ArrayList<>();
        for (int i = 0; i < 500; i++) lake.add(new HeatSources.Located(lava, 0.1));
        assertTrue(HeatSources.airWithSources(15, lake) <= 1100 + 1e-9);
    }

    @Test
    void radiationFromLavaDominatesAtThreeMetres() {
        HeatSources.Spec lava = HeatSources.Spec.parse("1100,0.10,1.0,0.9,1.0");
        double q = HeatSources.radiantFlux(33, List.of(new HeatSources.Located(lava, 3)));
        // Real-world order of magnitude: kW/m² (painful within seconds at > ~2.5 kW/m²).
        assertTrue(q > 2000 && q < 20000, "q = " + q);
    }

    @Test
    void windChillFollowsTheIndex() {
        // JAG/TI: -10 °C at 30 km/h ≈ -20 °C.
        assertEquals(-20.0, Atmosphere.feelsLike(-10, 30 / 3.6, 0.5), 0.6);
        assertEquals(5.0, Atmosphere.feelsLike(5, 0, 0.5), 1e-9);
    }
}

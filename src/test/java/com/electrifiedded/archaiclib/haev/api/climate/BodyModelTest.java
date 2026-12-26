package com.electrifiedded.archaiclib.haev.api.climate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Thermoregulation sanity against real-world physiology. */
class BodyModelTest {

    private static final ClimateConfig.Body P = new ClimateConfig.Body();

    private static BodyModel.State run(BodyModel.Environment env, BodyModel.Clothing cloth, double seconds) {
        BodyModel.State s = new BodyModel.State();
        for (double t = 0; t < seconds; t += 1) BodyModel.step(s, env, cloth, P, 1, 20);
        return s;
    }

    @Test
    void comfortableRoomKeepsTheCoreSteady() {
        BodyModel.Environment env = new BodyModel.Environment(24, 0.2, 0.5, false, false, 0, 0, 0);
        BodyModel.State s = run(env, new BodyModel.Clothing(0.6, 1, 1), 3600);
        assertEquals(36.9, s.coreC, 0.6, "core after an hour indoors");
        assertTrue(s.skinC > 31 && s.skinC < 35.5, "skin " + s.skinC);
    }

    @Test
    void icyWaterCausesHypothermiaWithinAnHour() {
        BodyModel.Environment env = new BodyModel.Environment(2, 0, 1, true, false, 0, 0, 0);
        BodyModel.State s = run(env, new BodyModel.Clothing(0.5, 1, 1), 3600);
        assertTrue(s.coreC < 35.0, "core after 1 h in 2 °C water: " + s.coreC);
        assertTrue(s.coreC > 20, "but not absurdly fast: " + s.coreC);
    }

    @Test
    void tenMinutesInIcyWaterIsNotYetHypothermia() {
        BodyModel.Environment env = new BodyModel.Environment(2, 0, 1, true, false, 0, 0, 0);
        BodyModel.State s = run(env, new BodyModel.Clothing(0.5, 1, 1), 600);
        assertTrue(s.coreC > 35.0, "cold-water immersion takes longer than 10 min: " + s.coreC);
    }

    @Test
    void warmClothesBeatTheColdAir() {
        BodyModel.Environment env = new BodyModel.Environment(-15, 5, 0.6, false, false, 0, 0, 0);
        BodyModel.State light = run(env, new BodyModel.Clothing(0.5, 1, 1), 2400);
        BodyModel.State warm = run(env, new BodyModel.Clothing(2.5, 0.3, 1), 2400);
        assertTrue(warm.skinC > light.skinC + 3, warm.skinC + " vs " + light.skinC);
        assertTrue(light.coreC < 37.4, "shivering must not overheat the core: " + light.coreC);
    }

    @Test
    void hotHumidAirIsWorseThanHotDryAir() {
        BodyModel.Environment dry = new BodyModel.Environment(44, 1, 0.15, false, false, 0, 600, 200);
        BodyModel.Environment humid = new BodyModel.Environment(44, 1, 0.9, false, false, 0, 600, 200);
        BodyModel.State d = run(dry, new BodyModel.Clothing(0.5, 1, 1), 1800);
        BodyModel.State h = run(humid, new BodyModel.Clothing(0.5, 1, 1), 1800);
        assertTrue(h.coreC > d.coreC + 0.3, "humid " + h.coreC + " vs dry " + d.coreC);
    }

    @Test
    void stagesFollowThresholds() {
        assertEquals(BodyModel.Stage.NORMAL, BodyModel.stageOf(36.9, P));
        assertEquals(BodyModel.Stage.MILD_HYPOTHERMIA, BodyModel.stageOf(34.5, P));
        assertEquals(BodyModel.Stage.HEAT_STROKE, BodyModel.stageOf(41.0, P));
        assertTrue(BodyModel.Stage.LETHAL_COLD.cold());
        assertTrue(BodyModel.Stage.LETHAL_HEAT.hot());
    }

    @Test
    void largeStepsStayFinite() {
        BodyModel.State s = new BodyModel.State();
        BodyModel.Environment env = new BodyModel.Environment(1100, 0, 0.1, false, false, 40000, 0, 0);
        BodyModel.step(s, env, BodyModel.Clothing.NONE, P, 100, 200);
        assertTrue(Double.isFinite(s.coreC) && Double.isFinite(s.skinC));
    }
}

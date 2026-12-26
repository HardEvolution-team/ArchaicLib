package com.electrifiedded.archaiclib.haev.api.ree;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests the power semantics of {@link ElectricalSignal} — the readout every REE meter and the
 * generator's {@code output()} report. The three waveform types compute real (average) power
 * differently, and AC additionally distinguishes real from apparent power via the power factor;
 * these are the numbers players see, so they're pinned to their textbook definitions here.
 */
class ElectricalSignalTest {

    private static final double EPS = 1e-9;

    @Test
    void dcPowerIsVoltageTimesCurrent() {
        ElectricalSignal s = ElectricalSignal.dc(120.0, 2.0);
        assertEquals(240.0, s.power(), EPS);
        assertEquals(240.0, s.apparentPower(), EPS);
        assertEquals(1.0, s.powerFactor(), EPS);
    }

    @Test
    void acRealPowerUsesPowerFactor() {
        // 120 Vrms, 2 Arms, 60 degrees phase -> pf = cos60 = 0.5, real power = 120W, apparent = 240VA.
        ElectricalSignal s = ElectricalSignal.ac(120.0, 2.0, 50.0, Math.toRadians(60));
        assertEquals(0.5, s.powerFactor(), 1e-9);
        assertEquals(120.0, s.power(), 1e-6, "real power = Vrms*Irms*cos(phi)");
        assertEquals(240.0, s.apparentPower(), EPS, "apparent power = Vrms*Irms");
    }

    @Test
    void acPurelyResistiveHasUnityPowerFactor() {
        ElectricalSignal s = ElectricalSignal.ac(230.0, 5.0, 50.0, 0.0);
        assertEquals(1.0, s.powerFactor(), EPS);
        assertEquals(1150.0, s.power(), 1e-6);
    }

    @Test
    void pulsedPowerAveragesOverDutyCycle() {
        // 100V, 3A pulses at 50% duty -> average power is half the on-state power.
        ElectricalSignal s = ElectricalSignal.pulsed(100.0, 3.0, 1000.0, 0.5);
        assertEquals(150.0, s.power(), 1e-6, "P = Vpeak*Ipeak*duty");
        assertEquals(300.0, s.apparentPower(), EPS, "apparent uses peak levels");
    }

    @Test
    void deadSignalHasNoPower() {
        assertEquals(0.0, ElectricalSignal.DEAD.power(), EPS);
    }
}

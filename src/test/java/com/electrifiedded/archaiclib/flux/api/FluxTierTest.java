package com.electrifiedded.archaiclib.flux.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FluxTierTest {

    @Test
    void voltages() {
        assertEquals(8, FluxTier.voltage(0));
        assertEquals(32, FluxTier.voltage(1));
        assertEquals(128, FluxTier.voltage(2));
        assertEquals(2048, FluxTier.voltage(4));
        assertEquals(Long.MAX_VALUE, FluxTier.voltage(FluxTier.ANY));
    }

    @Test
    void tierOfRoundsUp() {
        assertEquals(0, FluxTier.tierOf(8));
        assertEquals(1, FluxTier.tierOf(9));
        assertEquals(1, FluxTier.tierOf(32));
        assertEquals(2, FluxTier.tierOf(33));
        for (int t = 0; t < 20; t++) assertEquals(t, FluxTier.tierOf(FluxTier.voltage(t)));
    }

    @Test
    void mulSaturates() {
        assertEquals(Long.MAX_VALUE, FluxUtil.mulSat(Long.MAX_VALUE, 2));
        assertEquals(128, FluxUtil.mulSat(32, 4));
    }
}

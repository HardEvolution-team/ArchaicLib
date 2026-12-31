package com.electrifiedded.archaiclib.flux.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FluxUnitsTest {

    @Test
    void oneUnit() {
        long oneHyeu = FluxUnit.QUANTA_PER_HYEU;
        assertEquals(oneHyeu, FluxUnits.EU.toQuanta(1));
        assertSame(FluxUnits.HYEU, FluxUnits.FE);
        assertEquals(oneHyeu, FluxUnits.FE.toQuanta(1));
        // 3 FE in, 3 FE out: no remainder lost
        assertEquals(3, FluxUnits.FE.fromQuanta(FluxUnits.FE.toQuanta(3)));
    }

    @Test
    void formats() {
        assertEquals("12.5 HYEU", FluxUnits.format(FluxUnit.QUANTA_PER_HYEU * 25 / 2));
    }
}

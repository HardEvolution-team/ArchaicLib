package com.electrifiedded.archaiclib.flux.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class FluxTextTest {

    @Test
    void plainAmounts() {
        assertEquals("1000 HYEU", FluxText.rewrite("1000 RF"));
        assertEquals("Energy: 100 HYEU/t", FluxText.rewrite("Energy: 100 FE/t"));
        assertEquals("1 HYEU", FluxText.rewrite("1 RF"));
        assertEquals("1,000,000 HYEU", FluxText.rewrite("1,000,000 RF"));
    }

    @Test
    void prefixes() {
        assertEquals("1.5M HYEU", FluxText.rewrite("1.5M RF"));
        assertEquals("1.5 MHYEU", FluxText.rewrite("1.5 MRF"));
        assertEquals("5kHYEU", FluxText.rewrite("5kRF"));
        assertEquals("1k HYEU", FluxText.rewrite("1k RF"));
    }

    @Test
    void ranges() {
        assertEquals("500 / 1000 HYEU", FluxText.rewrite("500 / 1000 FE"));
        assertEquals("5k/10k HYEU", FluxText.rewrite("5k/10k RF"));
    }

    @Test
    void formatCodesAndBareUnits() {
        assertEquals("\u00a7a1000 \u00a77HYEU", FluxText.rewrite("\u00a7a1000 \u00a77RF"));
        assertEquals("Stores HYEU", FluxText.rewrite("Stores RF"));
        assertEquals("Uses HYEU", FluxText.rewrite("Uses Forge Energy"));
    }

    @Test
    void ic2EuIsHyeu() {
        assertEquals("512 HYEU/t", FluxText.rewrite("512 EU/t"));
        assertEquals("Storage: 40,000 / 40,000 HYEU", FluxText.rewrite("Storage: 40,000 / 40,000 EU"));
        assertEquals("GTEU mode, EUROPE", FluxText.rewrite("GTEU mode, EUROPE"));
    }

    @Test
    void leavesOtherWordsAlone() {
        String s = "RFTools FEATURE REFINED 100 mB";
        assertEquals(s, FluxText.rewrite(s));
        String noUnit = "Hello world";
        assertSame(noUnit, FluxText.rewrite(noUnit));
    }

    @org.junit.jupiter.api.Test
    void otherUnits() {
        assertEquals("500 HYEU/t", FluxText.rewrite("500 J/t"));
        assertEquals("1.5 HYEU", FluxText.rewrite("1.5 MJ"));
        assertEquals("600 / 1200 HYEU", FluxText.rewrite("600 / 1200 HE"));
        assertEquals("JEI 5 Jumps", FluxText.rewrite("JEI 5 Jumps"));
    }
}

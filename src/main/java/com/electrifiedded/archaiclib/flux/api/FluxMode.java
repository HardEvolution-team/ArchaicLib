package com.electrifiedded.archaiclib.flux.api;

import com.electrifiedded.archaiclib.flux.core.FluxConfig;

/** How the whole energy system behaves. Chosen once per instance in the config. */
public enum FluxMode {
    /** Plain numbers: no voltage, no tiers, no explosions. IC2 and GregTech tiers are ignored. */
    FE,
    /** IC2 rules: packets at the source tier's voltage, partial packets allowed, overvoltage explodes. */
    EU,
    /** GregTech rules: voltage times amperage, only whole amps move, both sides limit amperage. */
    GTEU;

    public boolean tiered() {
        return this != FE;
    }

    public static FluxMode current() {
        return FluxConfig.mode;
    }
}

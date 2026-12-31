package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.api.FluxMode;

/** Mode switches called from patched IC2 and GregTech code. Every method keeps the operand stack shape. */
public final class FluxRules {
    private FluxRules() {}

    /** IC2: do overloaded cables melt and sinks explode? Its own config still applies when they may. */
    public static boolean cableEffects(boolean configured) {
        return configured && FluxMode.current().tiered();
    }

    /** GregTech: highest voltage a machine or cable takes. Without tiers there is no such thing. */
    public static long maxVoltage(long rated) {
        return rated <= 0 || FluxMode.current().tiered() ? rated : Long.MAX_VALUE;
    }

    /** GregTech: heat a cable gets from too much voltage or current. */
    public static int cableHeat(int heat) {
        return FluxMode.current().tiered() ? heat : 0;
    }
}

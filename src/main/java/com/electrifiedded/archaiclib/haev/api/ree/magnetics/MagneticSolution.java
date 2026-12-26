package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import java.util.List;

/**
 * The solved magnetic operating point of one grid: for each {@link MagneticCore}, the flux density it
 * carries, the heat its core losses dissipate, and the attractive force at its pole — everything the
 * world-effects layer needs to heat/melt the iron and pull nearby items. World-free data.
 *
 * @param cores      the cores this solution describes (parallel to the per-core arrays)
 * @param fluxB      flux density B in each core, tesla (already saturation-clipped)
 * @param lossWatts  core-loss power in each core, watts (hysteresis + eddy; 0 for DC)
 * @param forceN     attractive pole force of each core, newtons (raw physics, pre-gameplay-scaling)
 * @param frequencyHz the drive frequency this was solved at (0 for DC), for reference
 */
public record MagneticSolution(List<MagneticCore> cores,
                               double[] fluxB, double[] lossWatts, double[] forceN,
                               double frequencyHz) {

    public static MagneticSolution empty() {
        return new MagneticSolution(List.of(), new double[0], new double[0], new double[0], 0);
    }
}

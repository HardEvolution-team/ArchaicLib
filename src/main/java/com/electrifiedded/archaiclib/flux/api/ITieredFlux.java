package com.electrifiedded.archaiclib.flux.api;

/**
 * Optional tier data for an {@link IFluxStorage}, used in {@link FluxMode#EU} and
 * {@link FluxMode#GTEU}. In {@link FluxMode#FE} it is ignored.
 *
 * <p>Amounts stay in quanta; one EU of voltage is one HYEU.</p>
 */
public interface ITieredFlux extends IFluxStorage {

    /** Highest tier accepted without damage, or {@link FluxTier#ANY}. */
    default int getInputTier() {
        return FluxTier.ANY;
    }

    /** Tier this storage sends at, or {@link FluxTier#ANY} for untiered sources. */
    default int getOutputTier() {
        return FluxTier.ANY;
    }

    /** Packets (IC2) or amps (GregTech) per transfer on the input side. */
    default long getInputAmperage() {
        return Long.MAX_VALUE;
    }

    /** Packets (IC2) or amps (GregTech) per transfer on the output side. */
    default long getOutputAmperage() {
        return 1;
    }

    /** Called when energy arrives above {@link #getInputTier()}. Typically: explode. */
    default void onOvervoltage(int tier) {}
}

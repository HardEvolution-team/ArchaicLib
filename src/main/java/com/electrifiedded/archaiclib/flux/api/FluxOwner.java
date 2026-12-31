package com.electrifiedded.archaiclib.flux.api;

/**
 * Implemented by the machine components whose charge field was replaced with a {@link FluxBuffer}.
 * This is the raw store: it knows nothing of sides, transfer limits or change listeners. To move
 * energy in and out of a block use {@link FluxUtil#get}, which honours the owning mod's rules.
 */
public interface FluxOwner {
    /** Stored amount only. Safe during construction and NBT load, when limits are not known yet. */
    FluxBuffer uf$data();

    /** The same buffer with its capacity refreshed from the component. */
    FluxBuffer uf$flux();
}

package com.electrifiedded.archaiclib.flux.api;

import javax.annotation.Nullable;
import java.math.BigInteger;

/**
 * The Unified Flux energy capability.
 *
 * <p>Nothing is bounded: not the stored amount, not the capacity, not a single transfer.
 * The {@code long} methods are the fast path; the {@code *Exact} methods take and return
 * {@link BigInteger} for any amount (the only limit is memory: about 2^2^31, far past
 * anything a double can express). The {@code long} getters saturate at {@code Long.MAX_VALUE}.</p>
 *
 * <p>Implement the {@code *Exact} transfer methods if your storage can take more than
 * {@code Long.MAX_VALUE} at once; the defaults clamp to one {@code long} operation.</p>
 *
 * <p>Unit: every amount is in flux quanta; 1 HYEU (= 1 EU) = {@link FluxUnit#QUANTA_PER_HYEU} quanta.
 * Convert with {@link FluxUnits}: e.g. {@code FluxUnits.FE.toQuanta(fe)}.</p>
 */
public interface IFluxStorage {

    /** @return how much was (or, when simulating, would be) accepted; between 0 and {@code amount} */
    long receiveFlux(long amount, boolean simulate);

    /** @return how much was (or, when simulating, would be) extracted; between 0 and {@code amount} */
    long extractFlux(long amount, boolean simulate);

    /** Any-size receive. Default: one long operation (fine for storages that cannot hold more). */
    default BigInteger receiveFluxExact(BigInteger amount, boolean simulate) {
        if (amount.signum() <= 0) return BigInteger.ZERO;
        return BigInteger.valueOf(receiveFlux(FluxMath.saturate(amount), simulate));
    }

    /** Any-size extract. Default: one long operation. */
    default BigInteger extractFluxExact(BigInteger amount, boolean simulate) {
        if (amount.signum() <= 0) return BigInteger.ZERO;
        return BigInteger.valueOf(extractFlux(FluxMath.saturate(amount), simulate));
    }

    /** Stored amount, saturated to {@code Long.MAX_VALUE}. */
    long getStored();

    /** Capacity, saturated to {@code Long.MAX_VALUE}. */
    long getCapacity();

    default BigInteger getStoredExact() {
        return BigInteger.valueOf(getStored());
    }

    /** @return exact capacity, or {@code null} if the storage has no limit */
    @Nullable
    default BigInteger getCapacityExact() {
        return isUnlimited() ? null : BigInteger.valueOf(getCapacity());
    }

    default boolean isUnlimited() {
        return false;
    }

    boolean canReceive();

    boolean canExtract();
}

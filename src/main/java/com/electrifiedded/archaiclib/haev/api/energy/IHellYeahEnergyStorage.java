package com.electrifiedded.archaiclib.haev.api.energy;

import javax.annotation.Nonnull;

/**
 * The HellYeah energy capability — anything that can hold, receive or emit {@link Energy}.
 *
 * <p>Modelled after Forge's {@code IEnergyStorage} but with no classic caps: amounts are
 * arbitrary-precision {@link Energy}, capacity may be {@link Energy#MAX} (truly unlimited), and a
 * per-operation throughput cap can also be {@link Energy#MAX} (transfer as much as fits in one go).
 *
 * <p>All methods take a {@code simulate} flag: when {@code true} the storage is not mutated and the
 * return value is what <em>would</em> happen. This lets the network compute a fair split before
 * committing, and lets item charging preview transfers.
 *
 * <p>Tiles that expose this capability should return it from {@code getCapability} for the
 * {@link EnergyCapability#ENERGY} token.
 */
public interface IHellYeahEnergyStorage {

    /**
     * Offer energy to this storage.
     *
     * @param amount   how much is being offered ({@link Energy#MAX} = "as much as you'll take")
     * @param simulate if {@code true}, don't actually store it
     * @return the amount actually accepted (0..amount, never negative, never {@code MAX})
     */
    @Nonnull
    Energy receive(@Nonnull Energy amount, boolean simulate);

    /**
     * Request energy out of this storage.
     *
     * @param amount   how much is wanted ({@link Energy#MAX} = "give me everything you can")
     * @param simulate if {@code true}, don't actually remove it
     * @return the amount actually extracted (0..amount)
     */
    @Nonnull
    Energy extract(@Nonnull Energy amount, boolean simulate);

    /** Current stored energy. */
    @Nonnull
    Energy getStored();

    /** Maximum this storage can hold; may be {@link Energy#MAX} for unlimited. */
    @Nonnull
    Energy getCapacity();

    /**
     * Largest amount that may move in or out per single {@code receive}/{@code extract} call.
     * {@link Energy#MAX} means no per-operation throttle. Used by the network as a per-tick,
     * per-node transfer limit.
     */
    @Nonnull
    default Energy getMaxThroughput() {
        return Energy.MAX;
    }

    /** Whether this storage will ever accept energy (a pure generator's output buffer might not). */
    default boolean canReceive() {
        return true;
    }

    /** Whether this storage will ever give energy up (a pure consumer's input buffer might not). */
    default boolean canExtract() {
        return true;
    }

    /** Remaining free space; {@link Energy#MAX} when the capacity is unlimited. */
    @Nonnull
    default Energy getFreeSpace() {
        Energy cap = getCapacity();
        return cap.isUnbounded() ? Energy.MAX : cap.subtract(getStored());
    }
}

package com.electrifiedded.archaiclib.haev.api.energy;

import javax.annotation.Nonnull;

/**
 * Stateless helpers for moving {@link Energy} between two {@link IHellYeahEnergyStorage}s. Every
 * move is atomic in the sense that it first simulates both sides, takes the smaller of what the
 * source can give and the sink can take, and only then commits — so no energy is ever created or
 * lost, even when a throughput or capacity limit clips the amount.
 */
public final class EnergyTransfer {

    private EnergyTransfer() {}

    /**
     * Move up to {@code max} energy from {@code source} into {@code sink}.
     *
     * @return the amount actually moved (0 if either side refused)
     */
    @Nonnull
    public static Energy move(@Nonnull IHellYeahEnergyStorage source,
                              @Nonnull IHellYeahEnergyStorage sink,
                              @Nonnull Energy max) {
        if (!max.isPositive()) return Energy.ZERO;

        // What the source could give and the sink could take, without committing.
        Energy offered = source.extract(max, true);
        if (!offered.isPositive()) return Energy.ZERO;

        Energy accepted = sink.receive(offered, true);
        if (!accepted.isPositive()) return Energy.ZERO;

        // Commit exactly the agreed amount on both sides.
        source.extract(accepted, false);
        sink.receive(accepted, false);
        return accepted;
    }

    /** Move as much as possible (bounded only by the two storages' own limits). */
    @Nonnull
    public static Energy move(@Nonnull IHellYeahEnergyStorage source,
                              @Nonnull IHellYeahEnergyStorage sink) {
        return move(source, sink, Energy.MAX);
    }

    /**
     * Charge an item's storage from a source (e.g. a machine draining into a battery in its
     * charge slot). Convenience alias for {@link #move} with the item as the sink.
     */
    @Nonnull
    public static Energy chargeItem(@Nonnull IHellYeahEnergyStorage source,
                                    @Nonnull IHellYeahEnergyStorage item,
                                    @Nonnull Energy max) {
        return move(source, item, max);
    }

    /**
     * Discharge an item's storage into a sink (e.g. a battery in a discharge slot powering a
     * machine). Convenience alias for {@link #move} with the item as the source.
     */
    @Nonnull
    public static Energy dischargeItem(@Nonnull IHellYeahEnergyStorage item,
                                       @Nonnull IHellYeahEnergyStorage sink,
                                       @Nonnull Energy max) {
        return move(item, sink, max);
    }
}

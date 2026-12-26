package com.electrifiedded.archaiclib.haev.api.multiblock;

/**
 * Implemented by an energy OUTPUT part (e.g. an IC2 energy output hatch) so the controller can
 * push the multiblock's generated EU into it for emission onto the grid, without the api
 * package depending on the concrete hatch classes.
 */
public interface IEnergyOutputPart {

    /** Add up to {@code amount} EU into this part's buffer; return the amount actually accepted. */
    double fillBuffer(double amount);

    /** Remaining space (EU) in this part's buffer. */
    double getFreeSpace();
}

package com.electrifiedded.archaiclib.haev.api.multiblock;

/**
 * Implemented by an energy INPUT part (e.g. an IC2 energy input hatch) so the controller can
 * pull buffered EU out of it to power the multiblock, without the api package depending on the
 * concrete hatch classes.
 */
public interface IEnergyInputPart {

    /** Remove up to {@code max} EU from this part's buffer; return the amount actually removed. */
    double drainBuffer(double max);

    /** Current buffered EU available to the controller. */
    double getBuffer();
}

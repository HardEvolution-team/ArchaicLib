package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

/**
 * A device that wants to be told the magnetic field of its grid after each solve — a magnetometer.
 * The network manager measures the strongest core flux in the grid the device belongs to and reports
 * it here. Purely a readout: implementing this never affects the circuit.
 */
public interface IFieldSensor {

    /**
     * Report the grid's peak magnetic field after a solve.
     *
     * @param teslaPeak   the strongest core's flux density in the grid, tesla (0 if no energized core)
     * @param frequencyHz the drive frequency (0 for DC) — an AC field is what heats/melts iron
     */
    void onFieldMeasured(double teslaPeak, double frequencyHz);

    /** Extended readout: peak field plus strongest recovered winding current in the grid. */
    default void onFieldMeasured(double teslaPeak, double frequencyHz, double currentAmps,
                                 double turns, double coreLengthM, double coreAreaM2) {
        onFieldMeasured(teslaPeak, frequencyHz);
    }
}

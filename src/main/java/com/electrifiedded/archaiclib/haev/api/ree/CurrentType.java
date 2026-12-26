package com.electrifiedded.archaiclib.haev.api.ree;

/**
 * The waveform a source produces. Determines how the {@link ElectricalSignal}'s frequency/duty
 * fields are interpreted and how the network models the source when building a circuit.
 */
public enum CurrentType {
    /**
     * Direct current: constant polarity and magnitude. Frequency is ignored. Modelled as a plain DC
     * voltage source; the diode bridge passes it (nearly) unchanged.
     */
    DC,

    /**
     * Alternating current: the potential across the rails is a sinusoid at the source's frequency.
     * Modelled as an AC phasor source; reactive elements (inductors/capacitors) present frequency
     * dependent impedance, and the diode bridge rectifies it toward DC.
     */
    AC,

    /**
     * Pulsed DC: fixed polarity, but switched on/off at the source's frequency with a configurable
     * duty cycle. The average (DC) level is {@code peak * duty}; the frequency here is the pulse
     * repetition rate, not a sinusoid frequency.
     */
    PULSED_DC
}

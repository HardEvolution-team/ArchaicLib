package com.electrifiedded.archaiclib.haev.api.ree.circuit;

import com.electrifiedded.archaiclib.haev.api.ree.Complex;

/**
 * The time function a {@link Component.VoltageSource} drives, for the time-domain
 * ({@link Circuit#solveTransient transient}) solver. The steady-state solvers keep using the
 * source's phasor/DC value; this is what makes a pulsed source actually pulse, an AC source actually
 * swing through zero, and a rectifier's reservoir capacitor actually ripple.
 *
 * <ul>
 *   <li>{@link Shape#DC}: constant {@code level}.</li>
 *   <li>{@link Shape#SINE}: {@code offset + level·√2·sin(2πft + phase)} — {@code level} is RMS,
 *       matching the phasor convention used everywhere else in the REE.</li>
 *   <li>{@link Shape#SQUARE}: {@code offset + level} for the first {@code duty} fraction of each
 *       period, {@code offset} for the rest — pulsed DC.</li>
 * </ul>
 */
public record Waveform(Shape shape, double level, double frequencyHz, double duty,
                       double phaseRad, double offset) {

    public enum Shape { DC, SINE, SQUARE }

    public static Waveform dc(double volts) {
        return new Waveform(Shape.DC, volts, 0, 1, 0, 0);
    }

    public static Waveform sine(double rmsVolts, double frequencyHz) {
        return new Waveform(Shape.SINE, rmsVolts, frequencyHz, 1, 0, 0);
    }

    public static Waveform square(double highVolts, double frequencyHz, double duty) {
        return new Waveform(Shape.SQUARE, highVolts, frequencyHz, Math.min(1, Math.max(0, duty)), 0, 0);
    }

    /** Instantaneous value at absolute time {@code t} seconds. */
    public double valueAt(double t) {
        return switch (shape) {
            case DC -> level;
            case SINE -> offset + level * Math.sqrt(2) * Math.sin(2 * Math.PI * frequencyHz * t + phaseRad);
            case SQUARE -> {
                if (frequencyHz <= 0) yield offset + level * duty;
                double cycles = frequencyHz * t + phaseRad / (2 * Math.PI);
                double frac = cycles - Math.floor(cycles);
                yield offset + (frac < duty ? level : 0);
            }
        };
    }

    /** Whether the value changes with time (sets the transient step size). */
    public boolean isTimeVarying() {
        return shape != Shape.DC && frequencyHz > 0;
    }

    /**
     * The single value the steady-state solvers use: the DC level, the RMS phasor for a sine, the
     * cycle average for a square wave (what the pre-transient engine always did).
     */
    public Complex steadyStateValue() {
        return switch (shape) {
            case DC -> Complex.real(level);
            case SINE -> Complex.polar(level, phaseRad);
            case SQUARE -> Complex.real(offset + level * duty);
        };
    }
}

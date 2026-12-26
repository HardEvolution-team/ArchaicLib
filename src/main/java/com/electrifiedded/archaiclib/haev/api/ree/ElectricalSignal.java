package com.electrifiedded.archaiclib.haev.api.ree;

/**
 * An immutable description of what a source drives onto the rails, or what a meter reads: waveform
 * type, voltage, current, and (for AC/pulsed) the frequency and — for pulsed — the duty cycle, plus
 * an AC phase angle. This is the "nameplate" a generator is configured with and the result a
 * network reports back after solving a circuit.
 *
 * <p>Conventions:
 * <ul>
 *   <li>{@code voltage} / {@code current} are RMS for AC, the steady level for DC, and the peak
 *       (on-state) level for pulsed DC.</li>
 *   <li>{@code frequency} is Hz: the sinusoid frequency for AC, the pulse repetition rate for
 *       pulsed DC, ignored (0) for DC.</li>
 *   <li>{@code dutyCycle} is 0..1: the on-fraction for pulsed DC, 1 otherwise.</li>
 *   <li>{@code phase} is the AC voltage/current phase difference in radians; its cosine is the
 *       power factor.</li>
 * </ul>
 */
public final class ElectricalSignal {

    public static final ElectricalSignal DEAD = new ElectricalSignal(CurrentType.DC, 0, 0, 0, 1, 0);

    private final CurrentType type;
    private final double voltage;
    private final double current;
    private final double frequency;
    private final double dutyCycle;
    private final double phase;

    public ElectricalSignal(CurrentType type, double voltage, double current,
                            double frequency, double dutyCycle, double phase) {
        this.type = type;
        this.voltage = voltage;
        this.current = current;
        this.frequency = Math.max(0, frequency);
        this.dutyCycle = Math.min(1, Math.max(0, dutyCycle));
        this.phase = phase;
    }

    public static ElectricalSignal dc(double voltage, double current) {
        return new ElectricalSignal(CurrentType.DC, voltage, current, 0, 1, 0);
    }

    public static ElectricalSignal ac(double rmsVoltage, double rmsCurrent, double frequency, double phase) {
        return new ElectricalSignal(CurrentType.AC, rmsVoltage, rmsCurrent, frequency, 1, phase);
    }

    public static ElectricalSignal pulsed(double peakVoltage, double peakCurrent,
                                          double frequency, double dutyCycle) {
        return new ElectricalSignal(CurrentType.PULSED_DC, peakVoltage, peakCurrent, frequency, dutyCycle, 0);
    }

    public CurrentType type()      { return type; }
    public double voltage()        { return voltage; }
    public double current()        { return current; }
    public double frequency()      { return frequency; }
    public double dutyCycle()      { return dutyCycle; }
    public double phase()          { return phase; }

    /** Power factor: {@code cos(phase)} for AC, 1 for DC/pulsed (resistive by definition here). */
    public double powerFactor() {
        return type == CurrentType.AC ? Math.cos(phase) : 1.0;
    }

    /**
     * Real (average) power delivered, in watts.
     * <ul>
     *   <li>DC: {@code P = V * I}.</li>
     *   <li>AC: {@code P = Vrms * Irms * cos(phi)} — the true power, not apparent power.</li>
     *   <li>Pulsed DC: {@code P = Vpeak * Ipeak * duty} — averaged over the on/off cycle.</li>
     * </ul>
     */
    public double power() {
        return switch (type) {
            case DC -> voltage * current;
            case AC -> voltage * current * powerFactor();
            case PULSED_DC -> voltage * current * dutyCycle;
        };
    }

    /** Apparent power {@code S = V * I} (VA) — equals real power except for AC with a phase shift. */
    public double apparentPower() {
        return voltage * current;
    }

    @Override
    public String toString() {
        return switch (type) {
            case DC -> String.format("DC %.3gV %.3gA (%.3gW)", voltage, current, power());
            case AC -> String.format("AC %.3gVrms %.3gArms @%.3gHz pf=%.2f (%.3gW)",
                    voltage, current, frequency, powerFactor(), power());
            case PULSED_DC -> String.format("Pulsed %.3gV %.3gA @%.3gHz duty=%.0f%% (%.3gW)",
                    voltage, current, frequency, dutyCycle * 100, power());
        };
    }
}

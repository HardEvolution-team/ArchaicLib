package com.electrifiedded.archaiclib.haev.api.thermal;

/**
 * Pure temperature physics — no World, no MC types, fully unit-testable. All temperatures are in
 * degrees Celsius.
 *
 * <p>The one law here is Newton's law of cooling: an object relaxes toward its ambient temperature
 * at a rate set by its {@link ThermalProperties}. Over {@code dtTicks} the closed-form step is
 * {@code T' = ambient + (T - ambient) * exp(-k * dt)} — stable for any dt (unlike a raw Euler step),
 * so a slice that only gets visited every 30 ticks still lands in the right place.
 */
public final class ThermalMath {

    /** Below this °C gap an item is considered settled at ambient (stops the sim visiting it). */
    public static final double EQUILIBRIUM_EPSILON = 0.15;

    private ThermalMath() {}

    /**
     * Relax {@code current} toward {@code ambient} over {@code dtTicks}, at the material's response
     * rate. Returns the new temperature. {@code dtTicks} may be large (amortized sweeps) — the
     * exponential keeps it stable and never overshoots.
     */
    public static double step(double current, double ambient, ThermalProperties props, double dtTicks) {
        if (dtTicks <= 0) return current;
        double decay = Math.exp(-props.responseRate() * dtTicks);
        return ambient + (current - ambient) * decay;
    }

    /** Whether {@code current} is within {@link #EQUILIBRIUM_EPSILON} of {@code ambient}. */
    public static boolean isSettled(double current, double ambient) {
        return Math.abs(current - ambient) <= EQUILIBRIUM_EPSILON;
    }

    /**
     * Count-weighted average of two stacks' temperatures — used when stacks merge so the combined
     * pile carries the physically-correct blended temperature rather than whichever stack won.
     */
    public static double mix(double tempA, int countA, double tempB, int countB) {
        int total = countA + countB;
        if (total <= 0) return tempA;
        return (tempA * countA + tempB * countB) / total;
    }
}

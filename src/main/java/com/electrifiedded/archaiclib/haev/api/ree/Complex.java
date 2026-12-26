package com.electrifiedded.archaiclib.haev.api.ree;

/**
 * A minimal immutable complex number, used by the Realistic Energy Engine for AC phasor math:
 * impedances ({@code R + jX}), phasor voltages/currents, and the complex-valued linear system the
 * {@link com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit MNA solver} builds for steady-state AC.
 *
 * <p>Backed by {@code double}. Unlike the HellYeah {@link com.electrifiedded.archaiclib.haev.api.energy.Energy}
 * type (which is arbitrary-precision because a buffer may exceed {@code double} range), circuit
 * quantities are physical magnitudes — volts, amps, ohms — that sit comfortably in a double, and
 * the solver does many multiply/adds where {@code BigDecimal} would be far too slow.
 */
public final class Complex {

    public static final Complex ZERO = new Complex(0, 0);
    public static final Complex ONE = new Complex(1, 0);
    /** The imaginary unit {@code j} (engineers use j, not i, to avoid clashing with current). */
    public static final Complex J = new Complex(0, 1);

    public final double re;
    public final double im;

    private Complex(double re, double im) {
        this.re = re;
        this.im = im;
    }

    public static Complex of(double re, double im) {
        return new Complex(re, im);
    }

    public static Complex real(double re) {
        return new Complex(re, 0);
    }

    /** From polar form: magnitude and angle (radians). */
    public static Complex polar(double magnitude, double angleRad) {
        return new Complex(magnitude * Math.cos(angleRad), magnitude * Math.sin(angleRad));
    }

    public Complex add(Complex o) {
        return new Complex(re + o.re, im + o.im);
    }

    public Complex subtract(Complex o) {
        return new Complex(re - o.re, im - o.im);
    }

    public Complex multiply(Complex o) {
        return new Complex(re * o.re - im * o.im, re * o.im + im * o.re);
    }

    public Complex multiply(double s) {
        return new Complex(re * s, im * s);
    }

    public Complex divide(Complex o) {
        double denom = o.re * o.re + o.im * o.im;
        if (denom == 0) return ZERO;
        return new Complex((re * o.re + im * o.im) / denom, (im * o.re - re * o.im) / denom);
    }

    public Complex reciprocal() {
        return ONE.divide(this);
    }

    public Complex negate() {
        return new Complex(-re, -im);
    }

    /** {@code |z|} — the magnitude (RMS/peak amplitude of a phasor). */
    public double abs() {
        return Math.hypot(re, im);
    }

    /** {@code arg(z)} — the phase angle in radians, {@code (-pi, pi]}. */
    public double arg() {
        return Math.atan2(im, re);
    }

    public boolean isZero() {
        return re == 0 && im == 0;
    }

    @Override
    public String toString() {
        if (im == 0) return String.format("%.4g", re);
        return String.format("%.4g %s j%.4g", re, im < 0 ? "-" : "+", Math.abs(im));
    }
}

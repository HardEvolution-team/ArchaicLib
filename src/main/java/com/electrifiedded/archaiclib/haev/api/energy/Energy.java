package com.electrifiedded.archaiclib.haev.api.energy;

import javax.annotation.Nonnull;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * The HellYeah energy quantity — an immutable, arbitrary-precision amount of energy (unit: HE,
 * "HellYeah Energy").
 *
 * <p>Deliberately <b>not</b> capped at any classic limit. Java has no primitive wider than
 * {@code double}, so a quantity that must exceed {@link Double#MAX_VALUE} (or hold more than
 * {@code long} worth of whole units without precision loss) is backed by {@link BigDecimal}.
 * A machine can store {@code 10^400 HE} if it wants to; the network math stays exact.
 *
 * <p>Values are always {@code >= 0} (energy is never negative). Construction from a negative
 * clamps to {@link #ZERO}. Arithmetic that would go below zero clamps too, so callers never
 * juggle sign. All instances are immutable and safe to share across threads (the multiblock
 * framework validates off-thread, so immutability matters).
 *
 * <p>Java-25 note: this is a value-based class. Prefer {@link #equals(Object)} over {@code ==}.
 */
public final class Energy implements Comparable<Energy> {

    /** Precision ceiling for divisions / fractional operations (100 significant digits is plenty). */
    private static final MathContext MC = new MathContext(100, RoundingMode.HALF_UP);

    public static final Energy ZERO = new Energy(BigDecimal.ZERO);
    public static final Energy ONE = new Energy(BigDecimal.ONE);

    /**
     * A sentinel meaning "no upper bound". Used by storages that accept/hold energy without a
     * classic capacity cap. It compares greater than every finite {@code Energy}; arithmetic on
     * it stays {@code MAX} (saturating), so a MAX capacity minus any stored amount is still MAX.
     */
    public static final Energy MAX = new Energy();

    @Nonnull
    private final BigDecimal value; // null iff this is the MAX sentinel
    private final boolean unbounded;

    private Energy(@Nonnull BigDecimal value) {
        // Keep the natural representation (don't stripTrailingZeros) so toBigDecimal() returns what
        // the caller expects. Equality/hashCode are value-based (compareTo / stripped hash), so two
        // numerically-equal amounts still compare and hash equal regardless of scale.
        this.value = value.signum() < 0 ? BigDecimal.ZERO : value;
        this.unbounded = false;
    }

    private Energy() { // MAX sentinel
        this.value = BigDecimal.ZERO;
        this.unbounded = true;
    }

    // ------------------------------------------------------------------
    // Factories
    // ------------------------------------------------------------------

    public static Energy of(@Nonnull BigDecimal amount) {
        return amount.signum() <= 0 ? ZERO : new Energy(amount);
    }

    public static Energy of(long amount) {
        return amount <= 0 ? ZERO : new Energy(BigDecimal.valueOf(amount));
    }

    /**
     * From a {@code double}. Rejects NaN/Infinity (use {@link #MAX} for "unbounded"). Uses the
     * canonical string form of the double so {@code of(0.1)} is exactly {@code 0.1}, not the
     * binary-noise expansion.
     */
    public static Energy of(double amount) {
        if (Double.isNaN(amount)) return ZERO;
        if (Double.isInfinite(amount)) return MAX;
        return amount <= 0 ? ZERO : new Energy(BigDecimal.valueOf(amount));
    }

    /** Parses a decimal string ({@code "1000"}, {@code "1.5e9"}); {@code "MAX"} yields {@link #MAX}. */
    public static Energy parse(String s) {
        if (s == null || s.isEmpty()) return ZERO;
        if ("MAX".equals(s)) return MAX;
        try {
            return of(new BigDecimal(s));
        } catch (NumberFormatException e) {
            return ZERO;
        }
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    public boolean isUnbounded() { return unbounded; }
    public boolean isZero()      { return !unbounded && value.signum() == 0; }
    public boolean isPositive()  { return unbounded || value.signum() > 0; }

    /** The exact backing value. Throws for {@link #MAX} (it has no finite value). */
    @Nonnull
    public BigDecimal toBigDecimal() {
        if (unbounded) throw new ArithmeticException("MAX energy has no finite value");
        return value;
    }

    /** Lossy convenience for display/rendering; {@link #MAX} maps to {@link Double#MAX_VALUE}. */
    public double toDouble() {
        return unbounded ? Double.MAX_VALUE : value.doubleValue();
    }

    /** Lossy convenience; saturates at {@link Long#MAX_VALUE} rather than overflowing. */
    public long toLong() {
        if (unbounded) return Long.MAX_VALUE;
        return value.compareTo(LONG_MAX) >= 0 ? Long.MAX_VALUE : value.longValue();
    }

    private static final BigDecimal LONG_MAX = BigDecimal.valueOf(Long.MAX_VALUE);

    // ------------------------------------------------------------------
    // Arithmetic (all saturating & clamped to >= 0, all returning new instances)
    // ------------------------------------------------------------------

    public Energy add(@Nonnull Energy other) {
        if (unbounded || other.unbounded) return MAX;
        return new Energy(value.add(other.value));
    }

    /** Subtract, clamping at {@link #ZERO}. {@code MAX - anything = MAX}; {@code x - MAX = ZERO}. */
    public Energy subtract(@Nonnull Energy other) {
        if (unbounded) return MAX;
        if (other.unbounded) return ZERO;
        return new Energy(value.subtract(other.value));
    }

    public Energy multiply(long factor) {
        if (factor <= 0) return ZERO;
        if (unbounded) return MAX;
        return new Energy(value.multiply(BigDecimal.valueOf(factor)));
    }

    public Energy multiply(@Nonnull BigDecimal factor) {
        if (factor.signum() <= 0) return ZERO;
        if (unbounded) return MAX;
        return new Energy(value.multiply(factor, MC));
    }

    /** Divide by a positive divisor. {@code MAX / n = MAX}. Divisor {@code <= 0} yields {@link #ZERO}. */
    public Energy divide(long divisor) {
        if (divisor <= 0) return ZERO;
        if (unbounded) return MAX;
        return new Energy(value.divide(BigDecimal.valueOf(divisor), MC));
    }

    /** The smaller of the two (used to clamp a request to what's available/free). */
    public Energy min(@Nonnull Energy other) {
        return this.compareTo(other) <= 0 ? this : other;
    }

    /** The larger of the two. */
    public Energy max(@Nonnull Energy other) {
        return this.compareTo(other) >= 0 ? this : other;
    }

    // ------------------------------------------------------------------
    // Comparison
    // ------------------------------------------------------------------

    @Override
    public int compareTo(@Nonnull Energy o) {
        if (unbounded) return o.unbounded ? 0 : 1;
        if (o.unbounded) return -1;
        return value.compareTo(o.value);
    }

    public boolean greaterThan(@Nonnull Energy o) { return compareTo(o) > 0; }
    public boolean lessThan(@Nonnull Energy o)    { return compareTo(o) < 0; }
    public boolean atLeast(@Nonnull Energy o)     { return compareTo(o) >= 0; }

    // ------------------------------------------------------------------
    // Formatting / persistence
    // ------------------------------------------------------------------

    /** Compact human string with an SI suffix: {@code 1.50k HE}, {@code 3.20G HE}, {@code ∞ HE}. */
    public String toDisplayString() {
        if (unbounded) return "∞ HE";
        if (value.signum() == 0) return "0 HE";
        // Choose a suffix by magnitude. Beyond the named SI prefixes, fall back to scientific.
        String[] suffixes = {"", "k", "M", "G", "T", "P", "E", "Z", "Y", "R", "Q"};
        BigDecimal thousand = BigDecimal.valueOf(1000);
        BigDecimal v = value;
        int tier = 0;
        while (v.compareTo(thousand) >= 0 && tier < suffixes.length - 1) {
            v = v.divide(thousand, MC);
            tier++;
        }
        if (tier == suffixes.length - 1 && v.compareTo(thousand) >= 0) {
            return value.round(new MathContext(6, RoundingMode.HALF_UP)).toEngineeringString() + " HE";
        }
        return v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + suffixes[tier] + " HE";
    }

    /** Exact, round-trippable string form for NBT ({@code "MAX"} for the sentinel). */
    public String toStorageString() {
        return unbounded ? "MAX" : value.toPlainString();
    }

    @Override
    public String toString() {
        return unbounded ? "Energy[MAX]" : "Energy[" + value.toPlainString() + " HE]";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Energy other)) return false;
        if (unbounded || other.unbounded) return unbounded == other.unbounded;
        return value.compareTo(other.value) == 0;
    }

    @Override
    public int hashCode() {
        return unbounded ? Integer.MAX_VALUE : value.stripTrailingZeros().hashCode();
    }
}

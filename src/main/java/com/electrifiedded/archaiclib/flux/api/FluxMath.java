package com.electrifiedded.archaiclib.flux.api;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Helpers for the hybrid long / BigInteger arithmetic. */
public final class FluxMath {

    private FluxMath() {}

    public static boolean fitsLong(BigInteger v) {
        return v.bitLength() < 64;
    }

    /** Clamp to [0, Long.MAX_VALUE]. */
    public static long saturate(BigInteger v) {
        if (v.signum() <= 0) return 0;
        return fitsLong(v) ? v.longValue() : Long.MAX_VALUE;
    }

    public static BigInteger min(BigInteger a, BigInteger b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    /**
     * HYEU as whole quanta, rounded down. NaN and negative amounts are 0; infinity, which mods use for
     * "no limit", becomes the largest finite double.
     */
    public static BigInteger quanta(double hyeu) {
        if (!(hyeu > 0)) return BigInteger.ZERO;
        double scaled = hyeu * FluxUnit.QUANTA_PER_HYEU;
        if (scaled < 0x1p63) return BigInteger.valueOf((long) scaled);
        return new BigDecimal(Math.min(hyeu, Double.MAX_VALUE)).movePointRight(6).toBigInteger();
    }

    /** {@link #quanta} saturated to a {@code long}. */
    public static long quantaLong(double hyeu) {
        double scaled = hyeu * FluxUnit.QUANTA_PER_HYEU;
        return scaled > 0 ? (long) scaled : 0; // a double cast saturates and maps NaN to 0
    }

    /** Quanta as HYEU. Goes through BigDecimal once the amount leaves the {@code long} range. */
    public static double hyeu(BigInteger quanta) {
        return fitsLong(quanta) ? hyeu(quanta.longValue()) : new BigDecimal(quanta, 6).doubleValue();
    }

    public static double hyeu(long quanta) { return quanta / (double) FluxUnit.QUANTA_PER_HYEU; }

    /** A per-operation limit of Long.MAX_VALUE means "no limit". */
    public static BigInteger limit(long v) {
        return v == Long.MAX_VALUE ? null : BigInteger.valueOf(v);
    }
}

package com.electrifiedded.archaiclib.flux.api;

import java.math.BigInteger;

/** Fixed-point HYEU. One quantum is one micro-HYEU. */
public enum FluxUnit {
    HYEU;

    public static final long QUANTA_PER_HYEU = 1_000_000;
    private static final BigInteger SCALE = BigInteger.valueOf(QUANTA_PER_HYEU);

    public long toQuanta(long amount) { return FluxUtil.mulSat(Math.max(amount, 0), QUANTA_PER_HYEU); }
    public long fromQuanta(long amount) { return amount / QUANTA_PER_HYEU; }
    public BigInteger toQuanta(BigInteger amount) { return amount.max(BigInteger.ZERO).multiply(SCALE); }
    public BigInteger fromQuanta(BigInteger amount) { return amount.divide(SCALE); }
    public BigInteger toQuanta(double amount) { return FluxMath.quanta(amount); }
}

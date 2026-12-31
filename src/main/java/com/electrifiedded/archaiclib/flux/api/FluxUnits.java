package com.electrifiedded.archaiclib.flux.api;

import java.math.BigDecimal;
import java.math.BigInteger;

public final class FluxUnits {
    public static final FluxUnit HYEU = FluxUnit.HYEU;
    public static final FluxUnit EU = HYEU;
    public static final FluxUnit FE = HYEU;

    private FluxUnits() {}

    public static String format(BigInteger quanta) {
        return new BigDecimal(quanta, 6).stripTrailingZeros().toPlainString() + " HYEU";
    }

    public static String format(long quanta) { return format(BigInteger.valueOf(quanta)); }
}

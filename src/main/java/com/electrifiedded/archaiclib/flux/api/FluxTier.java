package com.electrifiedded.archaiclib.flux.api;

/**
 * Voltage tiers shared by IC2 and GregTech: tier t carries 8 * 4^t per packet.
 * Tier 1 = 32 (IC2 LV = GT LV), tier 0 = 8 (GT ULV). Tier numbers match in both mods.
 */
public final class FluxTier {

    /** A tier of -1 means "no tier": the side accepts or sends any voltage. */
    public static final int ANY = -1;
    /** Highest tier that still fits a long: 8 * 4^30 = 2^63. Capped one lower. */
    public static final int MAX_TIER = 29;

    private static final String[] GT_NAMES = {"ULV", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV",
            "UEV", "UIV", "UXV", "OpV", "MAX"};

    private FluxTier() {}

    /** Voltage in EU of one packet at {@code tier}. */
    public static long voltage(int tier) {
        if (tier < 0) return Long.MAX_VALUE;
        return tier >= MAX_TIER ? Long.MAX_VALUE : 8L << (2 * tier);
    }

    /** Exact voltage of any tier, no cap. */
    public static java.math.BigInteger voltageExact(int tier) {
        return java.math.BigInteger.valueOf(8).shiftLeft(2 * tier);
    }

    /** Lowest tier whose voltage is at least {@code eu}. */
    public static int tierOf(long eu) {
        if (eu <= 8) return 0;
        int bits = 64 - Long.numberOfLeadingZeros(eu - 1); // ceil(log2(eu))
        return Math.min(MAX_TIER, (bits - 3 + 1) / 2);
    }

    public static String name(int tier) {
        if (tier < 0) return "Any";
        return tier < GT_NAMES.length ? GT_NAMES[tier] : "MAX+" + (tier - GT_NAMES.length + 1);
    }
}

package com.electrifiedded.archaiclib.flux.api;

import java.math.BigInteger;

import static com.electrifiedded.archaiclib.flux.api.FluxUnit.QUANTA_PER_HYEU;

/** Replaces the primitive field instructions of patched mods. All forms share the FluxBuffer representation. */
public final class FluxFields {
    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private FluxFields() {}

    public static long readJ(FluxOwner owner) {
        FluxBuffer b = owner.uf$data();
        return b.getStored() < Long.MAX_VALUE ? b.getStored() / QUANTA_PER_HYEU
                : FluxUnit.HYEU.fromQuanta(b.getStoredExact()).min(LONG_MAX).longValue();
    }

    public static double readD(FluxOwner owner) {
        FluxBuffer b = owner.uf$data();
        return b.getStored() < Long.MAX_VALUE ? FluxMath.hyeu(b.getStored()) : FluxMath.hyeu(b.getStoredExact());
    }

    public static float readF(FluxOwner owner) { return (float) readD(owner); }

    public static long readMicro(FluxOwner owner) { return owner.uf$data().getStored(); }

    public static void writeMicro(FluxOwner owner, long value) { owner.uf$data().setStored(value); }

    public static void writeJ(FluxOwner owner, long value) {
        FluxBuffer b = owner.uf$data();
        if (value <= Long.MAX_VALUE / QUANTA_PER_HYEU) b.setStored(Math.max(0, value) * QUANTA_PER_HYEU);
        else b.setStored(FluxUnit.HYEU.toQuanta(BigInteger.valueOf(value)));
    }

    public static void writeD(FluxOwner owner, double value) {
        FluxBuffer b = owner.uf$data();
        // Round to the nearest quantum: values that came from readD must survive the round trip.
        if (value * QUANTA_PER_HYEU < Long.MAX_VALUE) b.setStored(Math.round(value * QUANTA_PER_HYEU));
        else b.setStored(FluxUnit.HYEU.toQuanta(value));
    }

    public static void writeF(FluxOwner owner, float value) { writeD(owner, value); }

    public static FluxBuffer capacityJ(FluxBuffer b, long value) {
        if (value <= Long.MAX_VALUE / QUANTA_PER_HYEU) b.updateCapacity(Math.max(0, value) * QUANTA_PER_HYEU);
        else b.updateCapacity(FluxUnit.HYEU.toQuanta(BigInteger.valueOf(value)));
        return b;
    }

    public static FluxBuffer capacityD(FluxBuffer b, double value) {
        if (value == Double.POSITIVE_INFINITY) b.setUnlimited();
        else if (value * QUANTA_PER_HYEU < Long.MAX_VALUE) b.updateCapacity(Math.round(value * QUANTA_PER_HYEU));
        else b.updateCapacity(FluxUnit.HYEU.toQuanta(value));
        return b;
    }

    public static FluxBuffer capacityF(FluxBuffer b, float value) { return capacityD(b, value); }

    public static FluxBuffer capacityMicro(FluxBuffer b, long value) {
        b.updateCapacity(value);
        return b;
    }
}

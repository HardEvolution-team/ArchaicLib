package com.electrifiedded.archaiclib.flux.api;

import com.electrifiedded.archaiclib.flux.core.FluxLookup;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;
import java.math.BigInteger;

public final class FluxUtil {

    private FluxUtil() {}

    /**
     * The energy port of a block side, whatever mod the block is from, or {@code null}. Transfers through
     * it follow the block's own rules (sides, limits, listeners). {@code null} asks for the block as a whole.
     */
    @Nullable
    public static IFluxStorage get(@Nullable TileEntity tile, @Nullable EnumFacing side) {
        return FluxLookup.get(tile, side);
    }

    /**
     * Moves up to {@code max} Flux from one storage to another. The amount is checked on both
     * sides first, so nothing is lost when the receiver takes less than the source offers.
     *
     * @return the amount moved
     */
    public static long transfer(IFluxStorage from, IFluxStorage to, long max) {
        FluxMode mode = FluxMode.current();
        if (mode.tiered()) {
            max = tieredLimit(mode, from, to, max);
            if (max <= 0) return 0;
        }
        long offered = from.extractFlux(max, true);
        if (offered <= 0) return 0;
        long accepted = to.receiveFlux(offered, true);
        if (accepted <= 0) return 0;
        long extracted = from.extractFlux(accepted, false);
        long received = to.receiveFlux(extracted, false);
        if (received < extracted) {
            // The receiver went back on its simulation; return the rest so energy is not lost.
            from.receiveFlux(extracted - received, false);
        }
        return received;
    }

    /**
     * Moves any amount, no ceiling. Stays on the long path while the amount fits in a long.
     *
     * @return the amount moved
     */
    public static BigInteger transferExact(IFluxStorage from, IFluxStorage to, BigInteger max) {
        if (max.signum() <= 0) return BigInteger.ZERO;
        if (FluxMath.fitsLong(max) && !FluxMode.current().tiered()) {
            return BigInteger.valueOf(transfer(from, to, max.longValue()));
        }
        FluxMode mode = FluxMode.current();
        if (mode.tiered()) {
            max = tieredLimitExact(mode, from, to, max);
            if (max.signum() <= 0) return BigInteger.ZERO;
        }
        BigInteger offered = from.extractFluxExact(max, true);
        if (offered.signum() <= 0) return BigInteger.ZERO;
        BigInteger accepted = to.receiveFluxExact(offered, true);
        if (accepted.signum() <= 0) return BigInteger.ZERO;
        BigInteger extracted = from.extractFluxExact(accepted, false);
        BigInteger received = to.receiveFluxExact(extracted, false);
        if (received.compareTo(extracted) < 0) from.receiveFluxExact(extracted.subtract(received), false);
        return received;
    }

    /** Moves everything the source holds that the receiver will take. */
    public static BigInteger transferAll(IFluxStorage from, IFluxStorage to) {
        return transferExact(from, to, from.getStoredExact());
    }

    /** Exact form of the tier rules: voltage and amperage are not capped either. */
    static BigInteger tieredLimitExact(FluxMode mode, IFluxStorage from, IFluxStorage to, BigInteger max) {
        int outTier = from instanceof ITieredFlux t ? t.getOutputTier() : FluxTier.ANY;
        if (outTier == FluxTier.ANY) return max;
        ITieredFlux dst = to instanceof ITieredFlux t ? t : null;
        int inTier = dst != null ? dst.getInputTier() : FluxTier.ANY;
        if (inTier != FluxTier.ANY && outTier > inTier) {
            dst.onOvervoltage(outTier);
            return BigInteger.ZERO;
        }
        BigInteger packet = euToFluxExact(FluxTier.voltageExact(outTier));
        long amps = ((ITieredFlux) from).getOutputAmperage();
        if (mode == FluxMode.GTEU && dst != null) amps = Math.min(amps, dst.getInputAmperage());
        BigInteger m = amps == Long.MAX_VALUE ? max : FluxMath.min(max, packet.multiply(BigInteger.valueOf(amps)));
        return mode == FluxMode.GTEU ? m.subtract(m.mod(packet)) : m;
    }

    public static BigInteger euToFluxExact(BigInteger eu) {
        return FluxUnits.EU.toQuanta(eu);
    }

    /**
     * Applies voltage and amperage rules. Returns 0 (after calling {@link ITieredFlux#onOvervoltage})
     * when the voltage is too high for the receiver.
     */
    static long tieredLimit(FluxMode mode, IFluxStorage from, IFluxStorage to, long max) {
        if (!(from instanceof ITieredFlux src) || src.getOutputTier() == FluxTier.ANY) return max;
        return tieredLimit(mode, src.getOutputTier(), src.getOutputAmperage(), to, max, false);
    }

    /** The same rules for a source that is not a Flux storage itself, e.g. a node of the IC2 grid. */
    public static long tieredLimit(FluxMode mode, int outTier, long amps, IFluxStorage to, long max, boolean simulate) {
        if (!mode.tiered() || outTier == FluxTier.ANY) return max;
        ITieredFlux dst = to instanceof ITieredFlux t ? t : null;
        int inTier = dst != null ? dst.getInputTier() : FluxTier.ANY;
        if (inTier != FluxTier.ANY && outTier > inTier) {
            if (!simulate && max > 0) dst.onOvervoltage(outTier);
            return 0;
        }
        long packet = euToFlux(FluxTier.voltage(outTier));
        if (mode == FluxMode.GTEU && dst != null) amps = Math.min(amps, dst.getInputAmperage());
        long limit = Math.min(max, mulSat(packet, amps));
        // GregTech moves whole amps only: round down to a multiple of the packet.
        return mode == FluxMode.GTEU ? limit - limit % packet : limit;
    }

    /** Flux worth of {@code eu}. */
    public static long euToFlux(long eu) {
        return FluxUnits.EU.toQuanta(eu);
    }

    public static long mulSat(long a, long b) {
        long hi = Math.multiplyHigh(a, b);
        long lo = a * b;
        return (hi == 0 && lo >= 0) ? lo : Long.MAX_VALUE;
    }

    /** Clamp to Forge Energy's int range. */
    public static int toInt(long v) {
        return v > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(v, 0);
    }
}

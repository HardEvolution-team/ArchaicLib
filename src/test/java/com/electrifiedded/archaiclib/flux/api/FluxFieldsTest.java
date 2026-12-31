package com.electrifiedded.archaiclib.flux.api;

import com.electrifiedded.archaiclib.flux.compat.forge.FePort;
import net.minecraftforge.energy.IEnergyStorage;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;

class FluxFieldsTest {
    private static final class Owner implements FluxOwner {
        final FluxBuffer buffer = FluxBuffer.unlimited();
        @Override public FluxBuffer uf$data() { return buffer; }
        @Override public FluxBuffer uf$flux() { return buffer; }
    }

    @Test void doublesOfAnySizeRoundTrip() {
        Owner o = new Owner();
        for (double v : new double[]{0, 0.1, 1e-6, 123456.789, 9e12, 1e20, 1.5e300, Double.MAX_VALUE}) {
            FluxFields.writeD(o, v);
            assertEquals(v, FluxFields.readD(o), Math.ulp(v) + 1e-9, "value " + v);
        }
        FluxFields.writeD(o, Double.POSITIVE_INFINITY);
        assertEquals(Double.MAX_VALUE, FluxFields.readD(o));
        FluxFields.writeD(o, Double.NaN);
        assertEquals(0, FluxFields.readD(o));
        FluxFields.writeD(o, -5);
        assertEquals(0, FluxFields.readD(o));
    }

    @Test void longsSaturateInsteadOfThrowing() {
        Owner o = new Owner();
        FluxFields.writeJ(o, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, FluxFields.readJ(o));
        o.buffer.setStored(BigInteger.TEN.pow(40));
        assertEquals(Long.MAX_VALUE, FluxFields.readJ(o));
    }

    @Test void infiniteCapacityMeansUnlimited() {
        assertTrue(FluxFields.capacityD(new FluxBuffer(1), Double.POSITIVE_INFINITY).isUnlimited());
    }

    @Test void loweringTheLimitDoesNotBurnEnergy() {
        FluxBuffer b = new FluxBuffer(1000);
        b.setStored(1000);
        b.updateCapacity(400);
        assertEquals(1000, b.getStored());
        assertEquals(0, b.receiveFlux(10, false));
        assertEquals(1000, b.extractFlux(2000, false));
    }

    @Test void saturatingHelpers() {
        assertEquals(Long.MAX_VALUE, FluxMath.quantaLong(Double.POSITIVE_INFINITY));
        assertEquals(0, FluxMath.quantaLong(Double.NaN));
        assertEquals(0, FluxMath.quantaLong(-1));
        assertEquals(1_500_000, FluxMath.quantaLong(1.5));
    }

    /** A storage that counts how often it really moved energy. */
    private static final class Fe implements IEnergyStorage {
        int stored, moves;
        @Override public int receiveEnergy(int max, boolean simulate) {
            int r = Math.min(max, 100 - stored);
            if (!simulate) { stored += r; moves++; }
            return r;
        }
        @Override public int extractEnergy(int max, boolean simulate) {
            int r = Math.min(max, stored);
            if (!simulate) { stored -= r; moves++; }
            return r;
        }
        @Override public int getEnergyStored() { return stored; }
        @Override public int getMaxEnergyStored() { return 100; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return true; }
    }

    @Test void forgePortMovesWholeUnitsOnly() {
        Fe fe = new Fe();
        FePort port = new FePort(fe);
        assertEquals(0, port.receiveFlux(999_999, false));
        assertEquals(0, fe.moves);
        assertEquals(2_000_000, port.receiveFlux(2_700_000, true));
        assertEquals(0, fe.stored);
        assertEquals(2_000_000, port.receiveFlux(2_700_000, false));
        assertEquals(98_000_000, port.receiveFlux(Long.MAX_VALUE, false));
        assertEquals(100, fe.stored);
        assertEquals(3_000_000, port.extractFlux(3_999_999, false));
        assertEquals(97, fe.stored);
    }
}

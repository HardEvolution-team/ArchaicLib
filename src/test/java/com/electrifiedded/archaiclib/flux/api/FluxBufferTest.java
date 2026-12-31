package com.electrifiedded.archaiclib.flux.api;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;

class FluxBufferTest {

    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);

    @Test
    void respectsCapacity() {
        FluxBuffer b = new FluxBuffer(1000);
        assertEquals(1000, b.receiveFlux(5000, false));
        assertEquals(0, b.receiveFlux(1, false));
        assertEquals(400, b.extractFlux(400, false));
        assertEquals(600, b.getStored());
    }

    @Test
    void simulateDoesNotMutate() {
        FluxBuffer b = new FluxBuffer(1000);
        assertEquals(1000, b.receiveFlux(5000, true));
        assertEquals(0, b.getStored());
    }

    @Test
    void promotesPastLongAndDemotesBack() {
        FluxBuffer b = FluxBuffer.unlimited();
        b.receiveFlux(Long.MAX_VALUE, false);
        b.receiveFlux(Long.MAX_VALUE, false);
        b.receiveFlux(10, false);
        assertEquals(MAX.multiply(BigInteger.TWO).add(BigInteger.TEN), b.getStoredExact());
        assertEquals(Long.MAX_VALUE, b.getStored(), "long view saturates");

        b.extractFlux(Long.MAX_VALUE, false);
        b.extractFlux(Long.MAX_VALUE, false);
        assertEquals(BigInteger.TEN, b.getStoredExact());
        assertEquals(10, b.getStored(), "back on the long fast path");
    }

    @Test
    void bigCapacityIsEnforced() {
        FluxBuffer b = new FluxBuffer(0);
        BigInteger cap = MAX.add(BigInteger.valueOf(100));
        b.setCapacity(cap);
        assertEquals(Long.MAX_VALUE, b.receiveFlux(Long.MAX_VALUE, false));
        assertEquals(100, b.receiveFlux(Long.MAX_VALUE, false));
        assertEquals(0, b.receiveFlux(1, false));
        assertEquals(cap, b.getStoredExact());
    }

    @Test
    void shrinkingCapacityClampsStored() {
        FluxBuffer b = FluxBuffer.unlimited();
        b.receiveFlux(Long.MAX_VALUE, false);
        b.receiveFlux(Long.MAX_VALUE, false);
        b.setCapacity(500);
        assertEquals(500, b.getStored());
        assertEquals(BigInteger.valueOf(500), b.getStoredExact());
    }

    @Test
    void perOperationLimits() {
        FluxBuffer b = new FluxBuffer(1000, 100, 30);
        assertEquals(100, b.receiveFlux(500, false));
        assertEquals(30, b.extractFlux(500, false));
    }

    @Test
    void transferIsLossless() {
        FluxBuffer from = new FluxBuffer(1000);
        from.setStored(1000);
        FluxBuffer to = new FluxBuffer(300);
        assertEquals(300, FluxUtil.transfer(from, to, Long.MAX_VALUE));
        assertEquals(700, from.getStored());
        assertEquals(300, to.getStored());
    }

    @Test
    void singleTransferBeyondLong() {
        BigInteger huge = BigInteger.TEN.pow(400); // past even Double.MAX_VALUE
        FluxBuffer from = FluxBuffer.unlimited();
        assertEquals(huge, from.receiveFluxExact(huge, false));
        FluxBuffer to = FluxBuffer.unlimited();
        assertEquals(huge, FluxUtil.transferAll(from, to));
        assertEquals(huge, to.getStoredExact());
        assertEquals(BigInteger.ZERO, from.getStoredExact());
        assertEquals(0, from.getStored(), "source is back on the long path");
    }

    @Test
    void exactRespectsBigCapacity() {
        FluxBuffer b = new FluxBuffer(0);
        BigInteger cap = BigInteger.TEN.pow(30);
        b.setCapacity(cap);
        assertEquals(cap, b.receiveFluxExact(BigInteger.TEN.pow(50), false));
        assertEquals(BigInteger.ZERO, b.receiveFluxExact(BigInteger.ONE, false));
    }

    @Test
    void exactFastPathMatchesLong() {
        FluxBuffer b = new FluxBuffer(1000);
        assertEquals(BigInteger.valueOf(1000), b.receiveFluxExact(BigInteger.valueOf(5000), false));
        assertEquals(1000, b.getStored());
    }
}

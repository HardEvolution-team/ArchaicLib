package com.electrifiedded.archaiclib.haev.api.energy;

import com.electrifiedded.archaiclib.haev.api.energy.network.EnergyNetwork;
import com.electrifiedded.archaiclib.haev.api.energy.network.IEnergyConnectable;
import net.minecraft.util.EnumFacing;
import org.junit.jupiter.api.Test;

import javax.annotation.Nullable;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-logic tests for the HellYeah energy system: the {@link Energy} value type (including
 * amounts far beyond {@code double}/{@code long} range), the default {@link EnergyStorage},
 * {@link EnergyTransfer} conservation, and {@link EnergyNetwork} fair distribution. None of this
 * touches live Minecraft state, so it runs in the plain JUnit source set.
 */
class EnergySystemTest {

    // ------------------------------------------------------------------
    // Energy value type
    // ------------------------------------------------------------------

    @Test
    void arithmeticIsExactAndClampedAtZero() {
        Energy a = Energy.of(1000);
        Energy b = Energy.of(250);
        assertEquals(Energy.of(1250), a.add(b));
        assertEquals(Energy.of(750), a.subtract(b));
        assertEquals(Energy.ZERO, b.subtract(a), "subtraction clamps at zero, never negative");
        assertEquals(Energy.of(4000), a.multiply(4));
        assertEquals(Energy.of(500), a.divide(2));
    }

    @Test
    void exceedsDoubleAndLongWithoutPrecisionLoss() {
        // 10^40 — far past Long.MAX (~9.2e18) and holding exact integer precision a double can't.
        BigDecimal huge = BigDecimal.TEN.pow(40);
        Energy e = Energy.of(huge);
        assertEquals(huge, e.toBigDecimal());
        assertEquals(Long.MAX_VALUE, e.toLong(), "saturates to long max, doesn't overflow");

        // Adding one is exact — a double would round this away entirely.
        Energy plusOne = e.add(Energy.ONE);
        assertEquals(huge.add(BigDecimal.ONE), plusOne.toBigDecimal());
        assertFalse(e.equals(plusOne), "10^40 and 10^40+1 are distinct");
    }

    @Test
    void maxSentinelSaturates() {
        assertTrue(Energy.MAX.isUnbounded());
        assertEquals(Energy.MAX, Energy.MAX.add(Energy.of(5)));
        assertEquals(Energy.MAX, Energy.MAX.subtract(Energy.of(5)));
        assertEquals(Energy.ZERO, Energy.of(5).subtract(Energy.MAX));
        assertTrue(Energy.MAX.greaterThan(Energy.of(BigDecimal.TEN.pow(100))));
    }

    @Test
    void storageStringRoundTrips() {
        Energy e = Energy.of(new BigDecimal("123456789012345678901234567890.5"));
        assertEquals(e, Energy.parse(e.toStorageString()));
        assertEquals(Energy.MAX, Energy.parse(Energy.MAX.toStorageString()));
    }

    // ------------------------------------------------------------------
    // EnergyStorage
    // ------------------------------------------------------------------

    @Test
    void storageRespectsCapacityAndThroughput() {
        EnergyStorage s = new EnergyStorage(Energy.of(1000), Energy.of(100), Energy.of(100));
        assertEquals(Energy.of(100), s.receive(Energy.of(500), false), "throttled to maxReceive");
        assertEquals(Energy.of(100), s.getStored());

        // Fill it up; capacity clamps the last receive.
        for (int i = 0; i < 20; i++) s.receive(Energy.of(100), false);
        assertEquals(Energy.of(1000), s.getStored());
        assertEquals(Energy.ZERO, s.receive(Energy.of(100), false), "full: accepts nothing");
    }

    @Test
    void unboundedStorageAcceptsEverything() {
        EnergyStorage s = new EnergyStorage(Energy.MAX);
        s.receive(Energy.of(BigDecimal.TEN.pow(200)), false);
        assertEquals(Energy.of(BigDecimal.TEN.pow(200)), s.getStored());
        assertTrue(s.getFreeSpace().isUnbounded());
    }

    @Test
    void internalMintAndConsumeBypassFlagsButRespectBounds() {
        // Generator buffer: can't be received into from the grid, but mints its own energy.
        EnergyStorage gen = EnergyStorage.generatorOnly(Energy.of(1000));
        assertEquals(Energy.ZERO, gen.receive(Energy.of(500), false), "grid can't push into a generator");
        assertEquals(Energy.of(500), gen.receiveInternal(Energy.of(500)), "but it mints internally");
        assertEquals(Energy.of(500), gen.receiveInternal(Energy.of(999)), "clamped to remaining capacity");
        assertEquals(Energy.of(1000), gen.getStored());

        // Consumer buffer: can't be extracted by the grid, but burns its own load.
        EnergyStorage con = EnergyStorage.consumerOnly(Energy.of(1000)).setStored(Energy.of(120));
        assertEquals(Energy.ZERO, con.extract(Energy.of(50), false), "grid can't pull from a consumer");
        assertEquals(Energy.of(50), con.consumeInternal(Energy.of(50)), "but it burns internally");
        assertEquals(Energy.of(70), con.consumeInternal(Energy.of(999)), "clamped to what's left");
        assertEquals(Energy.ZERO, con.getStored());
    }

    // ------------------------------------------------------------------
    // EnergyTransfer conservation
    // ------------------------------------------------------------------

    @Test
    void transferConservesEnergy() {
        EnergyStorage src = new EnergyStorage(Energy.of(1000)).setStored(Energy.of(1000));
        EnergyStorage dst = new EnergyStorage(Energy.of(300));
        Energy moved = EnergyTransfer.move(src, dst, Energy.MAX);
        assertEquals(Energy.of(300), moved, "clipped to sink capacity");
        assertEquals(Energy.of(700), src.getStored());
        assertEquals(Energy.of(300), dst.getStored());
        // total unchanged
        assertEquals(Energy.of(1000), src.getStored().add(dst.getStored()));
    }

    // ------------------------------------------------------------------
    // Network distribution
    // ------------------------------------------------------------------

    /** Minimal connectable wrapping one storage for distribution tests. */
    private record TestNode(EnergyStorage store, IEnergyConnectable.Role role)
            implements IEnergyConnectable {
        @Override public Role getEnergyRole() { return role; }
        @Nullable @Override public IHellYeahEnergyStorage getEnergyStorage(@Nullable EnumFacing side) { return store; }
    }

    @Test
    void networkMovesFromSourceToSinks() {
        EnergyStorage gen = new EnergyStorage(Energy.of(1000), Energy.MAX, Energy.of(600)).setStored(Energy.of(600));
        EnergyStorage m1 = EnergyStorage.consumerOnly(Energy.of(1000));
        EnergyStorage m2 = EnergyStorage.consumerOnly(Energy.of(1000));

        EnergyNetwork net = new EnergyNetwork();
        net.addNode(new TestNode(gen, IEnergyConnectable.Role.SOURCE));
        net.addNode(new TestNode(m1, IEnergyConnectable.Role.SINK));
        net.addNode(new TestNode(m2, IEnergyConnectable.Role.SINK));

        net.distribute();

        // All 600 handed out, and conserved (generator emptied).
        Energy delivered = m1.getStored().add(m2.getStored());
        assertEquals(Energy.of(600), delivered);
        assertEquals(Energy.ZERO, gen.getStored());
    }

    @Test
    void scarceSupplyIsSplitFairly() {
        // 100 available, two equal consumers wanting 1000 each -> 50/50 brownout.
        EnergyStorage gen = new EnergyStorage(Energy.MAX, Energy.MAX, Energy.of(100)).setStored(Energy.of(100));
        EnergyStorage m1 = EnergyStorage.consumerOnly(Energy.of(1000));
        EnergyStorage m2 = EnergyStorage.consumerOnly(Energy.of(1000));

        EnergyNetwork net = new EnergyNetwork();
        net.addNode(new TestNode(gen, IEnergyConnectable.Role.SOURCE));
        net.addNode(new TestNode(m1, IEnergyConnectable.Role.SINK));
        net.addNode(new TestNode(m2, IEnergyConnectable.Role.SINK));

        net.distribute();

        assertEquals(Energy.of(100), m1.getStored().add(m2.getStored()), "all available energy delivered");
        assertEquals(Energy.of(50), m1.getStored(), "equal split");
        assertEquals(Energy.of(50), m2.getStored());
    }
}

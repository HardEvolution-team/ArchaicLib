package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the pure voxel→circuit pipeline ({@link CircuitAssembler}): that same-polarity wire voxels
 * fuse into one electrical node across blocks, that opposite-polarity voxels sharing a block stay
 * separate (the "two wires in one block" guarantee), and that a source→wire→load grid solves to the
 * physically-correct operating point end to end. No World needed — hosts/devices are plain records.
 */
class CircuitAssemblerTest {

    // --- tiny in-memory hosts/devices ---

    private record Wire(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        public BlockPos wirePos() { return pos; }
        public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    /** A source or load that stamps between its + and − terminals; records the solved values. */
    private static final class Device implements IReeDevice {
        final BlockPos pos;
        final WireVoxel plus, minus;
        final Component stampAsSource; // if non-null, a voltage source; else a resistor load
        final double loadOhms;
        double solvedVoltage = Double.NaN;

        Device(BlockPos pos, WireVoxel plus, WireVoxel minus, Component src, double loadOhms) {
            this.pos = pos; this.plus = plus; this.minus = minus;
            this.stampAsSource = src; this.loadOhms = loadOhms;
        }

        public BlockPos wirePos() { return pos; }
        public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        public List<Terminal> terminals() {
            return List.of(new Terminal("+", plus.polarity(), plus),
                           new Terminal("-", minus.polarity(), minus));
        }
        public void stamp(Circuit c, Map<String, Integer> n) {
            int p = n.get("+"), m = n.get("-");
            if (stampAsSource != null) {
                c.add(new Component.VoltageSource(p, m, ((Component.VoltageSource) stampAsSource).volts()));
            } else {
                c.add(new Component.Resistor(p, m, loadOhms));
            }
        }
        public void onSolved(Circuit.Solution s, Map<String, Integer> n) {
            solvedVoltage = s.voltageAcross(n.get("+"), n.get("-"));
        }
    }

    private static Set<WireVoxel> set(WireVoxel... vs) {
        return new HashSet<>(List.of(vs));
    }

    // ------------------------------------------------------------------

    @Test
    void samePolarityVoxelsConnectAcrossBlocks() {
        // Source in block A, load in the adjacent block B. Their + sockets touch across the +X face
        // (A's cell x=15, B's cell x=0, same y,z); with copper wire they are distinct nodes joined by
        // a tiny resistor, so they must be electrically nearly equal (not necessarily the same node).
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 0, 8, Polarity.NEGATIVE),
                new Component.VoltageSource(0, 0, Complex.real(10)), 0);
        Device load = new Device(new BlockPos(1, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 0, 8, Polarity.NEGATIVE),
                null, 1000);

        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(List.of(source, load), List.of(source, load));
        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());
        int srcPlus = asm.deviceTerminalNodes().get(0).get("+");
        int loadPlus = asm.deviceTerminalNodes().get(1).get("+");
        double drop = s.voltageAcross(srcPlus, loadPlus);
        assertTrue(drop < 1e-3, "touching + sockets are near-equal across the copper join (drop=" + drop + ")");
    }

    @Test
    void oppositePolarityVoxelsInSameBlockStaySeparate() {
        // A + and a − voxel in the very same block, adjacent cells. They must NOT fuse — that's what
        // lets several independent wires share one block.
        WireVoxel plus = new WireVoxel(5, 5, 5, Polarity.POSITIVE);
        WireVoxel minus = new WireVoxel(6, 5, 5, Polarity.NEGATIVE);
        Wire w = new Wire(new BlockPos(2, 0, 0), set(plus, minus));

        Device dev = new Device(new BlockPos(2, 0, 0), plus, minus,
                new Component.VoltageSource(0, 0, Complex.real(5)), 0);
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(List.of(w, dev), List.of(dev));
        int p = asm.deviceTerminalNodes().get(0).get("+");
        int m = asm.deviceTerminalNodes().get(0).get("-");
        assertNotEquals(p, m, "opposite-polarity cells in one block are distinct nodes");
    }

    @Test
    void sourceThroughWireToLoadSolves() {
        // 12V source in block A, 1k load in the adjacent block B. BOTH rails cross the shared +X
        // face: A's + cell at x=15 touches B's + cell at x=0 (same y,z), and likewise for the −
        // cells. With ideal wire (no series R) the load sees the full 12V.
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 0, 8, Polarity.NEGATIVE),
                new Component.VoltageSource(0, 0, Complex.real(12)), 0);
        Device load = new Device(new BlockPos(1, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 0, 8, Polarity.NEGATIVE),
                null, 1000);

        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(List.of(source, load), List.of(source, load));

        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());
        for (int i = 0; i < asm.devices().size(); i++) {
            asm.devices().get(i).onSolved(s, asm.deviceTerminalNodes().get(i));
        }
        // Copper wire has a tiny series drop, so the 1k load sees just under the full 12V.
        assertEquals(12.0, load.solvedVoltage, 0.05, "copper wire delivers ~full source voltage to the load");
    }

    @Test
    void neutralWireBridgesSocketsAndCarriesCurrent() {
        // Neutral conductors fuse with anything. A source's + socket in block A reaches a load's +
        // socket in block C through a neutral wire pixel in the block B between them; likewise the −
        // rail. Prove the neutral cell fuses both ends onto one node and the load sees the source.
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 0, 8, Polarity.NEGATIVE),
                new Component.VoltageSource(0, 0, Complex.real(24)), 0);
        // Neutral pass-through block: a + rail pixel path and a − rail pixel path, both neutral.
        Wire bridge = new Wire(new BlockPos(1, 0, 0),
                set(WireVoxel.wire(0, 8, 8), WireVoxel.wire(15, 8, 8),
                    WireVoxel.wire(0, 0, 8), WireVoxel.wire(15, 0, 8)));
        // Fill the neutral run across the block so 0..15 are contiguous on each rail row.
        Set<WireVoxel> full = new HashSet<>(bridge.voxels());
        for (int x = 1; x < 15; x++) { full.add(WireVoxel.wire(x, 8, 8)); full.add(WireVoxel.wire(x, 0, 8)); }
        bridge = new Wire(new BlockPos(1, 0, 0), full);

        Device load = new Device(new BlockPos(2, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 0, 8, Polarity.NEGATIVE),
                null, 500);

        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(List.of(source, bridge, load), List.of(source, load));

        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());
        for (int i = 0; i < asm.devices().size(); i++) {
            asm.devices().get(i).onSolved(s, asm.deviceTerminalNodes().get(i));
        }
        // The neutral run carries current from source to load; copper drop over ~16 pixels is tiny.
        assertEquals(24.0, load.solvedVoltage, 0.1, "neutral wire delivers ~full source voltage");
    }

    @Test
    void consumerDrawsExpectedPowerFromSource() {
        // A 120 V source (1 Ω out) driving a 240 Ω lamp-like load in the adjacent block. The load
        // should see ~120·240/241 ≈ 119.5 V and draw ~0.498 A ≈ 59.5 W — the "how much did this
        // actually consume" number the lamp turns into brightness. Verifies the consumer path
        // end to end through the solver.
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 0, 8, Polarity.NEGATIVE),
                new Component.VoltageSource(0, 0, Complex.real(120)), 0);
        Device lamp = new Device(new BlockPos(1, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 0, 8, Polarity.NEGATIVE),
                null, 240);

        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(List.of(source, lamp), List.of(source, lamp));
        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());
        for (int i = 0; i < asm.devices().size(); i++) {
            asm.devices().get(i).onSolved(s, asm.deviceTerminalNodes().get(i));
        }
        double v = lamp.solvedVoltage;
        double i = v / 240.0;
        double watts = v * i;
        assertEquals(120.0, v, 0.5, "ideal wire delivers ~full source voltage to the consumer");
        assertTrue(watts > 55 && watts < 65, "consumer draws ~60 W (was " + watts + ")");
    }

    @Test
    void neutralPixelShortsOppositeSocketsInOneBlock() {
        // A + and − socket in the same block, one cell apart, are normally separate (the two-rail
        // guarantee). Drop a neutral pixel touching both and they collapse to (near) one node — a
        // short: the source drives a dead short through ~2 copper resistors, so V across ≈ 0.
        WireVoxel plus = new WireVoxel(5, 5, 5, Polarity.POSITIVE);
        WireVoxel minus = new WireVoxel(7, 5, 5, Polarity.NEGATIVE);
        WireVoxel neutral = WireVoxel.wire(6, 5, 5); // between them, adjacent to both
        Wire w = new Wire(new BlockPos(3, 0, 0), set(plus, minus, neutral));

        Device dev = new Device(new BlockPos(3, 0, 0), plus, minus,
                new Component.VoltageSource(0, 0, Complex.real(5)), 0);
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(List.of(w, dev), List.of(dev));
        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());
        // An ideal 5V source holds its terminal voltage, so the short shows up as a huge current
        // through the two ~1mΩ copper links bridging + to −. Anything > 100 A here means shorted.
        double shortCurrent = s.sourceCurrent(0).abs();
        assertTrue(shortCurrent > 100.0,
                "a neutral pixel bridging + and − shorts them (short current=" + shortCurrent + " A)");
    }

    @Test
    void copperRunHasLengthProportionalDrop() {
        // Same 100V source + tiny 0.01Ω load, connected two ways: (a) sockets touching directly across
        // one block face (≈1 copper link), (b) through a straight 16-pixel bridge (≈16 links). With a
        // tiny load the copper series R matters, so the long run delivers visibly less current/voltage.
        double vDirect = loadVoltageDirect();
        double vLong = loadVoltageThroughLongRun();
        assertTrue(vLong < vDirect - 1e-3,
                "long copper run delivers less (direct=" + vDirect + " long=" + vLong + ")");
    }

    /** 100V source in block A whose sockets touch a 0.01Ω load in block B directly (one copper link). */
    private double loadVoltageDirect() {
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 2, 8, Polarity.NEGATIVE),
                new Component.VoltageSource(0, 0, Complex.real(100)), 0);
        Device load = new Device(new BlockPos(1, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 2, 8, Polarity.NEGATIVE),
                null, 0.01);
        return solveLoad(List.of(source, load), load);
    }

    /** Same source+load one block farther apart, joined by a straight full-width (x=0..15) neutral run
     *  on each rail so the copper path is ~16 links long — no verticals (those would short the rails). */
    private double loadVoltageThroughLongRun() {
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 2, 8, Polarity.NEGATIVE),
                new Component.VoltageSource(0, 0, Complex.real(100)), 0);
        Set<WireVoxel> run = new HashSet<>();
        for (int x = 0; x <= 15; x++) { run.add(WireVoxel.wire(x, 8, 8)); run.add(WireVoxel.wire(x, 2, 8)); }
        Wire bridge = new Wire(new BlockPos(1, 0, 0), run);
        Device load = new Device(new BlockPos(2, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 2, 8, Polarity.NEGATIVE),
                null, 0.01);
        return solveLoad(List.of(source, bridge, load), load);
    }

    private double solveLoad(List<? extends IWireHost> hosts, Device load) {
        List<IReeDevice> devices = new ArrayList<>();
        for (IWireHost h : hosts) if (h instanceof IReeDevice d) devices.add(d);
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(hosts, devices);
        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());
        for (int i = 0; i < asm.devices().size(); i++) {
            asm.devices().get(i).onSolved(s, asm.deviceTerminalNodes().get(i));
        }
        return load.solvedVoltage;
    }
}

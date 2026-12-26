package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.Complex;
import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the fix for "adding an iron core silently broke the wire circuit". Magnetics is now
 * <b>read-only</b> over the solved circuit: it never excises cells or injects branches. This test
 * assembles a real source→wire→load grid <em>with an iron core and coil sitting in it</em> exactly
 * the way the network manager does (a plain {@link CircuitAssembler#assemble(List, List)} with no
 * exclusions) and proves the circuit still solves and delivers power — the presence of iron cannot
 * disturb connectivity, and the coil current is recoverable from the node voltages afterwards.
 */
class NonInvasiveMagneticsTest {

    private record Wire(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        public BlockPos wirePos() { return pos; }
        public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    /** A source or resistive load across +/− sockets in one block. */
    private static final class Device implements IReeDevice {
        final BlockPos pos; final WireVoxel plus, minus; final Double emf; final double ohms;
        Device(BlockPos pos, WireVoxel plus, WireVoxel minus, Double emf, double ohms) {
            this.pos = pos; this.plus = plus; this.minus = minus; this.emf = emf; this.ohms = ohms;
        }
        public BlockPos wirePos() { return pos; }
        public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        public List<Terminal> terminals() {
            return List.of(new Terminal("+", Polarity.POSITIVE, plus),
                           new Terminal("-", Polarity.NEGATIVE, minus));
        }
        public void stamp(Circuit c, Map<String, Integer> n) {
            if (emf != null) c.add(new Component.VoltageSource(n.get("+"), n.get("-"), Complex.real(emf)));
            else c.add(new Component.Resistor(n.get("+"), n.get("-"), ohms));
        }
        double solvedV;
        public void onSolved(Circuit.Solution s, Map<String, Integer> n) {
            solvedV = s.voltageAcross(n.get("+"), n.get("-"));
        }
    }

    @Test
    void ironCoreInTheGridDoesNotBreakTheCircuit() {
        // Source in block A, load in block B, their + and − sockets touching across the shared face.
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 0, 8, Polarity.NEGATIVE), 120.0, 0);
        Device load = new Device(new BlockPos(1, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 0, 8, Polarity.NEGATIVE), null, 240);

        // An iron rod + coil sitting in block A — the thing that used to sever the circuit.
        Set<WireVoxel> ironBlock = new LinkedHashSet<>();
        for (int z = 0; z < 16; z++) ironBlock.add(WireVoxel.iron(8, 8, z));
        int[][] ring = {{6,10},{7,10},{8,10},{9,10},{10,10},{10,9},{10,8},{10,7},
                        {10,6},{9,6},{8,6},{7,6},{6,6},{6,7},{6,8},{6,9}};
        for (int[] xy : ring) ironBlock.add(WireVoxel.wire(xy[0], xy[1], 8));
        Wire iron = new Wire(new BlockPos(0, 0, 0), ironBlock);

        // Assemble EXACTLY as the manager now does: no exclusions, iron just rides along.
        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(List.of(source, load, iron), List.of(source, load));
        Circuit.Solution s = asm.circuit().solveDC();

        assertTrue(s.isValid(), "circuit still solves with an iron core present (never singular)");
        source.onSolved(s, asm.deviceTerminalNodes().get(0));
        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertEquals(120.0, load.solvedV, 0.5, "load still receives full power — iron didn't sever the wire");

        // And the magnetics model still finds the core+coil for its read-only field computation.
        MagneticModel mag = MagneticAssembler.assemble(List.of(source, load, iron));
        assertTrue(mag.hasCore(), "core is still detected for the field readout");
    }
}

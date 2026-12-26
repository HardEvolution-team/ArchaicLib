package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards against the "dangling wire fragment silently kills the whole grid" failure. A stray piece of
 * player-laid wire that isn't connected to any device (a leftover stub, an accidental pixel, a run
 * that was cut mid-way) forms an isolated electrical island: its MNA matrix row is empty, so the
 * naive solve is singular and — worse — one singular island used to fail the <b>entire</b> grid's
 * solve, leaving even the properly-wired devices dead. This is the in-game "the power just turned
 * itself off" report: a forgotten stub anywhere in the grid blacked out everything.
 */
class DanglingWireTest {

    private record Wire(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        public BlockPos wirePos() { return pos; }
        public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    private static final class Device implements IReeDevice {
        final BlockPos pos; final WireVoxel plus, minus; final Double emf; final double ohms;
        double solvedV = Double.NaN;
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
        public void onSolved(Circuit.Solution s, Map<String, Integer> n) {
            solvedV = s.voltageAcross(n.get("+"), n.get("-"));
        }
    }

    @Test
    void danglingWireFragmentDoesNotKillTheGrid() {
        // A healthy source→load pair, sockets touching across the shared face.
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 0, 8, Polarity.NEGATIVE), 120.0, 0);
        Device load = new Device(new BlockPos(1, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 0, 8, Polarity.NEGATIVE), null, 240);

        // A stray stub of wire touching the source's + rail but going nowhere (an open branch):
        // one pixel fused to the rail, the rest dangling into the air. This is the leftover a player
        // leaves behind all the time, and it must NOT black out the grid.
        Set<WireVoxel> stub = new HashSet<>();
        stub.add(WireVoxel.wire(14, 8, 8));  // touches the source + socket cell x=15 -> fused to the rail
        stub.add(WireVoxel.wire(13, 8, 8));  // ... and one more hanging off it, connected to nothing else
        Wire dangling = new Wire(new BlockPos(0, 0, 0), stub);

        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(List.of(source, load, dangling), List.of(source, load));
        Circuit.Solution s = asm.circuit().solveDC();

        assertTrue(s.isValid(),
                "a dangling wire stub must not make the solve singular (the whole grid went dead)");
        source.onSolved(s, asm.deviceTerminalNodes().get(0));
        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertTrue(load.solvedV > 100.0,
                "the wired load still gets power despite the stray stub (load V=" + load.solvedV + ")");
    }

    @Test
    void fullyIsolatedWireIslandDoesNotKillTheGrid() {
        // Even a fragment touching NOTHING at all (a floating island of wire, its own electrical
        // component) must not sink the rest of the grid.
        Device source = new Device(new BlockPos(0, 0, 0),
                new WireVoxel(15, 8, 8, Polarity.POSITIVE),
                new WireVoxel(15, 0, 8, Polarity.NEGATIVE), 120.0, 0);
        Device load = new Device(new BlockPos(1, 0, 0),
                new WireVoxel(0, 8, 8, Polarity.POSITIVE),
                new WireVoxel(0, 0, 8, Polarity.NEGATIVE), null, 240);
        Set<WireVoxel> islandCells = new HashSet<>();
        for (int x = 0; x < 16; x++) islandCells.add(WireVoxel.wire(x, 3, 3)); // a whole run, touching nothing
        Wire island = new Wire(new BlockPos(5, 0, 0), islandCells);

        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(List.of(source, load, island), List.of(source, load));
        Circuit.Solution s = asm.circuit().solveDC();

        assertTrue(s.isValid(), "an isolated wire island must not make the solve singular");
        source.onSolved(s, asm.deviceTerminalNodes().get(0));
        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertTrue(load.solvedV > 100.0,
                "the wired load still gets power despite the floating island (load V=" + load.solvedV + ")");
    }
}

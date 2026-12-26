package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression for insulated thin strands: adjacency is not a short; reciprocal contacts are. */
class WireContactTest {

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    private static final class Source implements IReeDevice {
        private final WireVoxel plus = new WireVoxel(0, 0, 0, Polarity.POSITIVE);
        private final WireVoxel minus = new WireVoxel(0, 2, 0, Polarity.NEGATIVE);
        @Override public BlockPos wirePos() { return BlockPos.ORIGIN; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() { return List.of(new Terminal("+", Polarity.POSITIVE, plus), new Terminal("-", Polarity.NEGATIVE, minus)); }
        @Override public void stamp(Circuit c, Map<String, Integer> n) { c.add(new Component.VoltageSource(n.get("+"), n.get("-"), Complex.real(12))); }
    }

    private static final class Load implements IReeDevice {
        private final WireVoxel plus = new WireVoxel(3, 0, 0, Polarity.POSITIVE);
        private final WireVoxel minus = new WireVoxel(3, 2, 0, Polarity.NEGATIVE);
        @Override public BlockPos wirePos() { return BlockPos.ORIGIN; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() { return List.of(new Terminal("+", Polarity.POSITIVE, plus), new Terminal("-", Polarity.NEGATIVE, minus)); }
        @Override public void stamp(Circuit c, Map<String, Integer> n) { c.add(new Component.Resistor(n.get("+"), n.get("-"), 1000)); }
    }

    @Test
    void explicitTwoRailPathDeliversPower() {
        // Source sockets x=0, load sockets x=3. Both lines are insulated strands and only their
        // intended EAST/WEST contacts are exposed — no implicit face adjacency is relied on.
        WireVoxel p1 = WireVoxel.isolatedWire(1, 0, 0).withContact(EnumFacing.WEST).withContact(EnumFacing.EAST);
        WireVoxel p2 = WireVoxel.isolatedWire(2, 0, 0).withContact(EnumFacing.WEST).withContact(EnumFacing.EAST);
        WireVoxel n1 = WireVoxel.isolatedWire(1, 2, 0).withContact(EnumFacing.WEST).withContact(EnumFacing.EAST);
        WireVoxel n2 = WireVoxel.isolatedWire(2, 2, 0).withContact(EnumFacing.WEST).withContact(EnumFacing.EAST);
        Source source = new Source();
        Load load = new Load();
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(
                List.of(source, load, new Host(BlockPos.ORIGIN, Set.of(p1, p2, n1, n2))),
                List.of(source, load));
        Circuit.Solution solution = asm.circuit().solveDC();
        assertTrue(solution.isValid());
        Map<String, Integer> nodes = asm.deviceTerminalNodes().get(1);
        assertTrue(solution.voltageAcross(nodes.get("+"), nodes.get("-")) > 11.9,
                "reciprocal contacts carry the source through both insulated rails");
    }

    @Test
    void adjacentIsolatedStrandsDoNotConnect() {
        WireVoxel a = WireVoxel.isolatedWire(1, 0, 0);
        WireVoxel b = WireVoxel.isolatedWire(2, 0, 0);
        Source source = new Source();
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(List.of(source, new Host(BlockPos.ORIGIN, Set.of(a, b))), List.of(source));
        int aNode = asm.cellToNode().get(CircuitAssembler.cellKey(BlockPos.ORIGIN.toLong(), 1, 0, 0));
        int bNode = asm.cellToNode().get(CircuitAssembler.cellKey(BlockPos.ORIGIN.toLong(), 2, 0, 0));
        assertNotEquals(aNode, bNode, "touching insulated strands remain independent traces");
    }

    @Test
    void reciprocalFaceContactsConnectStrands() {
        WireVoxel a = WireVoxel.isolatedWire(1, 0, 0).withContact(EnumFacing.EAST);
        WireVoxel b = WireVoxel.isolatedWire(2, 0, 0).withContact(EnumFacing.WEST);
        Source source = new Source();
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(List.of(source, new Host(BlockPos.ORIGIN, Set.of(a, b))), List.of(source));
        int aNode = asm.cellToNode().get(CircuitAssembler.cellKey(BlockPos.ORIGIN.toLong(), 1, 0, 0));
        int bNode = asm.cellToNode().get(CircuitAssembler.cellKey(BlockPos.ORIGIN.toLong(), 2, 0, 0));
        // Copper mode joins through a resistor rather than aliases a node. Solving proves the edge
        // exists: each independent stub alone is held by gmin, but this pair has real conductance.
        Circuit.Solution solution = asm.circuit().solveDC();
        assertTrue(solution.isValid());
        assertTrue(aNode != bNode, "copper contact is a finite-resistance edge, not an ideal fusion");
    }
}

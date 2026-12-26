package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A source device whose two sockets are joined only by free-angle spans through mid-air nodes. */
class SpanLinkCircuitTest {

    @Test
    void currentFlowsThroughFreeNodeSpans() {
        BlockPos pos = new BlockPos(5, 64, 5);
        WireVoxel plus = new WireVoxel(8, 10, 0, Polarity.POSITIVE), minus = new WireVoxel(8, 5, 0, Polarity.NEGATIVE);
        class Gen implements IReeDevice, IWireHost {
            @Override public List<Terminal> terminals() {
                return List.of(new Terminal("+", Polarity.POSITIVE, plus), new Terminal("-", Polarity.NEGATIVE, minus));
            }
            @Override public BlockPos terminalPos(Terminal t) { return pos; }
            @Override public BlockPos wirePos() { return pos; }
            @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
            @Override public void stamp(Circuit c, Map<String, Integer> n) {
                int internal = c.newInternalNode();
                c.add(new Component.VoltageSource(internal, n.get("-"), com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform.dc(60)));
                c.add(new Component.Resistor(internal, n.get("+"), 0.12));
            }
        }
        Gen g = new Gen();
        long kp = CircuitAssembler.cellKey(pos.toLong(), 8, 10, 0), km = CircuitAssembler.cellKey(pos.toLong(), 8, 5, 0);
        long f1 = WireSpan.freeKey(1), f2 = WireSpan.freeKey(2);
        List<CircuitAssembler.Link> links = List.of(new CircuitAssembler.Link(kp, f1, 0.02),
                new CircuitAssembler.Link(f1, f2, 0.02), new CircuitAssembler.Link(f2, km, 0.02));
        CircuitAssembler.Assembly a = CircuitAssembler.assemble(List.of(g), List.of(g), Set.of(), Set.of(), links);
        Circuit.Solution s = a.circuit().solveTransient(1.0, 0.2, 0, null);
        double i = s.componentCurrentRms(a.linkComponents()[1]);
        assertEquals(60 / 0.18, i, 1.0, "nodes " + a.cellToNode() + " comps " + java.util.Arrays.toString(a.linkComponents()));
    }
}

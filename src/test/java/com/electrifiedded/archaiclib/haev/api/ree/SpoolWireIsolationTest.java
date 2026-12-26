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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Section-4 acceptance: laid wire is <b>insulated</b> — physically touching or crossing strands
 * never auto-fuse into one circuit. Only an explicit reciprocal face contact (a splice the player
 * makes on purpose, or a device socket) joins them. Verified in BOTH assembler modes: the default
 * per-voxel <em>copper mode</em> and the &gt;{@link CircuitAssembler#NODE_CAP}-cell <em>ideal
 * mode</em> fallback, since the coarser node model must not silently start fusing what the fine
 * model keeps separate.
 */
class SpoolWireIsolationTest {

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    /** Source with +/- sockets on one block edge, stamping {@code emf}. */
    private record Source(BlockPos pos, WireVoxel plus, WireVoxel minus, double emf) implements IReeDevice {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() {
            return List.of(new Terminal("+", Polarity.POSITIVE, plus),
                           new Terminal("-", Polarity.NEGATIVE, minus));
        }
        @Override public void stamp(Circuit c, Map<String, Integer> n) {
            c.add(new Component.VoltageSource(n.get("+"), n.get("-"), Complex.real(emf)));
        }
    }

    private record Load(BlockPos pos, WireVoxel plus, WireVoxel minus, double ohms,
                        double[] seenV) implements IReeDevice {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return Set.of(plus, minus); }
        @Override public List<Terminal> terminals() {
            return List.of(new Terminal("+", Polarity.POSITIVE, plus),
                           new Terminal("-", Polarity.NEGATIVE, minus));
        }
        @Override public void stamp(Circuit c, Map<String, Integer> n) {
            c.add(new Component.Resistor(n.get("+"), n.get("-"), ohms));
        }
        @Override public void onSolved(Circuit.Solution s, Map<String, Integer> n) {
            seenV[0] = s.voltageAcross(n.get("+"), n.get("-"));
        }
    }

    /**
     * A straight laid strand along X: consecutive voxels carry the reciprocal E/W contacts a real
     * splice-by-placement produces (each segment is explicitly joined only to its predecessor).
     */
    private static Set<WireVoxel> strand(int y, int z, int fromX, int toX, int by) {
        Set<WireVoxel> s = new LinkedHashSet<>();
        for (int x = fromX; x != toX + by; x += by) {
            WireVoxel v = WireVoxel.isolatedWire(x, y, z);
            if (x != fromX || by > 0) v = v.withContact(by > 0 ? EnumFacing.WEST : EnumFacing.EAST);
            if (x != toX)   v = v.withContact(by > 0 ? EnumFacing.EAST : EnumFacing.WEST);
            s.add(v);
        }
        return s;
    }

    @Test
    void touchingSpoolStrandsRemainTwoIslandsInCopperMode() {
        // Two strands through the same block, laid side by side (face-adjacent pixels) and even
        // crossing at the far end — no splice anywhere between them.
        Host block = new Host(BlockPos.ORIGIN, merge(
                strand(4, 4, 0, 15, 1),    // strand A along X at y=4
                strand(5, 4, 15, 0, -1))); // strand B along X at y=5 — hugging A the whole way
        Source src = new Source(BlockPos.ORIGIN,
                new WireVoxel(15, 4, 4, Polarity.POSITIVE),
                new WireVoxel(15, 5, 4, Polarity.NEGATIVE), 12);

        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(List.of(block, src), List.of(src));
        assertTrue(asm.circuit().solveDC().isValid());

        // Every A cell and its directly-touching B neighbour sit on different circuit nodes.
        for (int x = 0; x <= 15; x++) {
            Integer na = asm.cellToNode().get(key(0, 0, 0, x, 4, 4));
            Integer nb = asm.cellToNode().get(key(0, 0, 0, x, 5, 4));
            assertNotEquals(na, nb, "touching insulated strands stay electrically separate at x=" + x);
        }
    }

    @Test
    void crossingSpoolStrandsTransferNoPowerInCopperMode() {
        // Source feeds strand A only. Strand B touches A pixel-to-pixel and carries a load — the
        // load must read ZERO without an intentional splice.
        Source src = new Source(BlockPos.ORIGIN,
                new WireVoxel(0, 4, 4, Polarity.POSITIVE),
                new WireVoxel(0, 6, 6, Polarity.NEGATIVE), 120);
        // Minus rail is a proper fused strand back to the source's minus socket.
        Set<WireVoxel> minusRun = strand(6, 6, 15, 0, -1);
        Set<WireVoxel> voxels = merge(strand(4, 4, 0, 15, 1), minusRun);
        Load load = new Load(BlockPos.ORIGIN,
                new WireVoxel(3, 5, 4, Polarity.POSITIVE),   // B's pickup pixel, touching A below it
                new WireVoxel(3, 6, 6, Polarity.NEGATIVE), 1000, new double[1]);
        // Give strand B its body: a copy of A's line one pixel up, insulated.
        for (int x = 0; x <= 15; x++) {
            if (x == 3) continue; // the load's own socket occupies this cell's node role
            voxels.add(WireVoxel.isolatedWire(x, 5, 4)
                    .withContact(EnumFacing.WEST).withContact(EnumFacing.EAST));
        }
        Host block = new Host(BlockPos.ORIGIN, voxels);

        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(List.of(block, src, load), List.of(src, load));
        Circuit.Solution s = asm.circuit().solveDC();
        assertTrue(s.isValid());
        load.onSolved(s, asm.deviceTerminalNodes().get(1));
        assertEquals(0.0, load.seenV[0], 1e-6,
                "no power crosses into the touching-but-insulated second strand");
    }

    /**
     * The ideal-mode fallback (&gt; {@code NODE_CAP} conductor cells) uses coarse whole-run fusion —
     * but only along explicit reciprocal contacts. Two touching insulated runs must still resolve
     * to two independent nodes, not one merged blob.
     */
    @Test
    void idealModeDoesNotFuseTouchingInsulatedRuns() {
        // Two 16x16 planes (256 cells each, together past NODE_CAP=256) stacked one pixel apart:
        // every A cell touches a B cell, yet nothing may fuse across.
        Set<WireVoxel> voxels = new LinkedHashSet<>();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                voxels.add(WireVoxel.isolatedWire(x, 4, z));
                voxels.add(WireVoxel.isolatedWire(x, 5, z));
            }
        }
        Host block = new Host(BlockPos.ORIGIN, voxels);

        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(List.of(block), List.of());
        Integer aNode = asm.cellToNode().get(key(0, 0, 0, 8, 4, 8));
        Integer bNode = asm.cellToNode().get(key(0, 0, 0, 8, 5, 8));
        assertNotEquals(aNode, bNode,
                "the ideal-mode fallback must not merge touching insulated planes");

        // Positive control: expose one deliberate splice pair and exactly those two cells join...
        Set<WireVoxel> spliced = new LinkedHashSet<>(voxels);
        spliced.remove(WireVoxel.isolatedWire(7, 4, 7));
        spliced.remove(WireVoxel.isolatedWire(7, 5, 7));
        spliced.add(WireVoxel.isolatedWire(7, 4, 7).withContact(EnumFacing.UP));
        spliced.add(WireVoxel.isolatedWire(7, 5, 7).withContact(EnumFacing.DOWN));
        CircuitAssembler.Assembly asm2 = CircuitAssembler.assemble(List.of(new Host(BlockPos.ORIGIN, spliced)), List.of());
        // Copper semantics: the splice is a REAL resistor edge between the two cells' nodes
        // (conduction, not aliasing). Assert the joint pair exists among the stamped segments.
        long ka = key(0, 0, 0, 7, 4, 7), kb = key(0, 0, 0, 7, 5, 7);
        boolean joined = asm2.conductorEdges().stream().anyMatch(e ->
                (e.keyA() == ka && e.keyB() == kb) || (e.keyA() == kb && e.keyB() == ka));
        assertTrue(joined, "an explicit splice creates exactly the intended conductive joint");
    }

    private static long key(int bx, int by, int bz, int vx, int vy, int vz) {
        return CircuitAssembler.cellKey(new BlockPos(bx, by, bz).toLong(), vx, vy, vz);
    }

    private static Set<WireVoxel> merge(Set<WireVoxel> a, Set<WireVoxel> b) {
        Set<WireVoxel> all = new LinkedHashSet<>(a);
        all.addAll(b);
        return all;
    }
}

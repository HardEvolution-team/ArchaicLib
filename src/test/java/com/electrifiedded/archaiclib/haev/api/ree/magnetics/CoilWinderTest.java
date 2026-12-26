package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure acceptance tests for the rewritten auto-winder. Each test pins one of the planner's
 * guarantees: exact turn counts (no silent reduction), serial tree topology (no shorted turn),
 * leads that escape the assembler's wrap radius, per-slice fit around thicker cores, and — the
 * end-to-end gate — geometry that the REAL detection pipeline resolves into ONE live winding with
 * two circuit-connected terminals.
 */
class CoilWinderTest {

    /** A 1×1-voxel iron rod along Z through block (0,0,0), 16 voxels long. */
    private static final class Rod {
        final MagneticCore core;
        final List<CoilWinder.Cell> cells = new ArrayList<>();

        Rod() {
            double voxel = IronMaterial.VOXEL_SIZE;
            List<WireVoxel> iron = new ArrayList<>();
            for (int z = 0; z < 16; z++) iron.add(WireVoxel.iron(8, 8, z));
            // Reduce to a core the same way MagneticAssembler does.
            MagneticModel m = assemble(List.of(new Host(BlockPos.ORIGIN, new LinkedHashSet<>(iron))));
            core = m.cores().get(0);
            for (int z = 0; z < 16; z++) cells.add(new CoilWinder.Cell(8, 8, z));
        }
    }

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    private static MagneticModel assemble(List<IWireHost> hosts) {
        return MagneticAssembler.assemble(hosts);
    }

    /** Build the voxel world of (iron ∪ planned coil) with reciprocal contacts on every link. */
    private static List<IWireHost> fixture(Rod rod, CoilWinder.Plan p) {
        Map<CoilWinder.Cell, WireVoxel> strands = new HashMap<>();
        for (CoilWinder.Cell c : p.path()) {
            strands.put(c, WireVoxel.isolatedWire(Math.floorMod(c.x(), 16),
                    Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16)));
        }
        for (CoilWinder.Link link : p.links()) {
            EnumFacing face = face(link.a(), link.b());
            strands.put(link.a(), strands.get(link.a()).withContact(face));
            strands.put(link.b(), strands.get(link.b()).withContact(face.getOpposite()));
        }
        Set<WireVoxel> all = new LinkedHashSet<>();
        for (CoilWinder.Cell c : rod.cells) all.add(WireVoxel.iron(
                Math.floorMod(c.x(), 16), Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16)));
        all.addAll(strands.values());
        return List.of(new Host(BlockPos.ORIGIN, all));
    }

    @Test
    void planIsSerialTreeWithExactTurnsAndDistinctLeads() {
        Rod rod = new Rod();
        for (int n = 1; n <= 5; n++) {
            CoilWinder.Plan p = CoilWinder.plan(rod.core, rod.cells, n);
            assertNotNull(p, "n=" + n);
            assertEquals(n, p.turns(), "no silent turn reduction");
            assertNotEquals(p.leadA(), p.leadB(), "distinct leads");
            assertUnique(p.path());
            assertFaceAdjacentLinks(p);
            assertTreeTopology(p, n);
        }
    }

    @Test
    void tooManyTurnsRefusesInsteadOfSilentlyReducing() {
        Rod rod = new Rod(); // 16 cells, pitch 2 → max 8 turns fits... but rings need their slice:
        CoilWinder.Plan ok = CoilWinder.plan(rod.core, rod.cells, 7);
        assertNotNull(ok, "7 turns fit a 16-cell rod");
        assertNull(CoilWinder.plan(rod.core, rod.cells, 20),
                "an impossible request is rejected outright");
        assertNull(CoilWinder.plan(rod.core, rod.cells, 0), "zero turns is nonsense");
    }

    /** THE regression: wound geometry must come back as ONE winding with EXACTLY N turns. */
    @Test
    void generatedGeometryDetectsWithExactTurnCount() {
        Rod rod = new Rod();
        int n = 3;
        CoilWinder.Plan p = CoilWinder.plan(rod.core, rod.cells, n);
        assertNotNull(p);

        MagneticModel model = MagneticAssembler.assemble(fixture(rod, p));
        assertEquals(1, model.windings().size(),
                "exactly one winding emerges from the planned coil");
        Winding w = model.windings().get(0);
        assertEquals(n, Math.abs(w.turns()), 0.5,
                "detected turns match the request (got " + Math.abs(w.turns()) + ")");
    }

    /** And the terminals must reach the copper circuit after interior exclusion. */
    @Test
    void detectedTerminalsSurviveInTheCopperCircuit() {
        Rod rod = new Rod();
        CoilWinder.Plan p = CoilWinder.plan(rod.core, rod.cells, 3);
        assertNotNull(p);
        List<IWireHost> hosts = fixture(rod, p);

        MagneticModel model = MagneticAssembler.assemble(hosts);
        Winding w = model.windings().get(0);
        CircuitAssembler.Assembly asm =
                CircuitAssembler.assemble(hosts, List.of(), model.interiorCells());
        Integer na = asm.cellToNode().get(w.keyA());
        Integer nb = asm.cellToNode().get(w.keyB());
        assertNotNull(na, "terminal A is in the copper circuit");
        assertNotNull(nb, "terminal B is in the copper circuit");
        assertNotEquals(na, nb, "the two terminals sit on DIFFERENT nodes (a live coil)");
    }

    @Test
    void leadsEscapeTheWrapRadiusOnEveryAxis() {
        // Z rod covered above; build Y- and X-rod fixtures and require detection there too.
        for (int axisCase = 0; axisCase < 3; axisCase++) {
            Set<WireVoxel> iron = new LinkedHashSet<>();
            List<CoilWinder.Cell> cells = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                WireVoxel v = switch (axisCase) {
                    case 0 -> WireVoxel.iron(i, 8, 8);   // X rod
                    case 1 -> WireVoxel.iron(8, i, 8);   // Y rod
                    default -> WireVoxel.iron(8, 8, i);  // Z rod
                };
                iron.add(v);
                int x = axisCase == 0 ? i : 8, y = axisCase == 1 ? i : 8, z = axisCase == 2 ? i : 8;
                cells.add(new CoilWinder.Cell(x, y, z));
            }
            MagneticCore core = MagneticAssembler.assemble(
                    List.of(new Host(BlockPos.ORIGIN, new LinkedHashSet<>(iron)))).cores().get(0);
            CoilWinder.Plan p = CoilWinder.plan(core, cells, 3);
            assertNotNull(p, "axis=" + axisCase);

            MagneticModel model = MagneticAssembler.assemble(fixtureCells(iron, cells, p));
            assertEquals(1, model.windings().size(), "axis=" + axisCase);
            assertEquals(3, Math.abs(model.windings().get(0).turns()), 0.5, "axis=" + axisCase);
        }
    }

    private static List<IWireHost> fixtureCells(Set<WireVoxel> iron, List<CoilWinder.Cell> ironCells,
                                                CoilWinder.Plan p) {
        Map<CoilWinder.Cell, WireVoxel> strands = new HashMap<>();
        for (CoilWinder.Cell c : p.path()) {
            strands.put(c, WireVoxel.isolatedWire(Math.floorMod(c.x(), 16),
                    Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16)));
        }
        for (CoilWinder.Link link : p.links()) {
            EnumFacing face = face(link.a(), link.b());
            strands.put(link.a(), strands.get(link.a()).withContact(face));
            strands.put(link.b(), strands.get(link.b()).withContact(face.getOpposite()));
        }
        Set<WireVoxel> all = new LinkedHashSet<>(iron);
        all.addAll(strands.values());
        return List.of(new Host(BlockPos.ORIGIN, all));
    }

    // ------------------------------------------------------------------
    // Topology assertions
    // ------------------------------------------------------------------

    private static void assertFaceAdjacentLinks(CoilWinder.Plan plan) {
        for (CoilWinder.Link link : plan.links()) {
            int d = Math.abs(link.a().x() - link.b().x())
                    + Math.abs(link.a().y() - link.b().y())
                    + Math.abs(link.a().z() - link.b().z());
            assertEquals(1, d, "every segment is a one-cell conductor step: " + link);
        }
    }

    /**
     * A proper solenoid is electrically a TREE: |links| = |cells| − 1, two degree-one ends (the
     * lead tips), everything else degree ≤ 2. A cycle would be a shorted turn.
     */
    private static void assertTreeTopology(CoilWinder.Plan plan, int expectedTurns) {
        Map<CoilWinder.Cell, Integer> degree = new HashMap<>();
        for (CoilWinder.Link link : plan.links()) {
            degree.merge(link.a(), 1, Integer::sum);
            degree.merge(link.b(), 1, Integer::sum);
        }
        assertEquals(plan.path().size() - 1, plan.links().size(),
                "tree topology (one connected acyclic run): no shorted-turn cycles");
        int ends = 0;
        for (Map.Entry<CoilWinder.Cell, Integer> e : degree.entrySet()) {
            assertTrue(e.getValue() <= 2, "no branch at " + e.getKey());
            if (e.getValue() == 1) ends++;
        }
        assertEquals(2, ends, "exactly two electrical ends");
    }

    private static void assertUnique(List<CoilWinder.Cell> cells) {
        Set<CoilWinder.Cell> unique = new java.util.HashSet<>(cells);
        assertEquals(unique.size(), cells.size(), "a winding plan must not duplicate a cell");
    }

    private static EnumFacing face(CoilWinder.Cell a, CoilWinder.Cell b) {
        int dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
        if (dx == 1) return EnumFacing.EAST;
        if (dx == -1) return EnumFacing.WEST;
        if (dy == 1) return EnumFacing.UP;
        if (dy == -1) return EnumFacing.DOWN;
        return dz == 1 ? EnumFacing.SOUTH : EnumFacing.NORTH;
    }
}

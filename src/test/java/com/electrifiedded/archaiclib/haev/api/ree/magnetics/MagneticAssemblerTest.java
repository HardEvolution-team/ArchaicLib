package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that cores and coils <em>self-assemble</em> from voxel geometry: an iron run becomes a core
 * with the right axis, and wire spiralling around it becomes a winding with the right turn count —
 * with no block ever declaring "I am a transformer".
 */
class MagneticAssemblerTest {

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        public BlockPos wirePos() { return pos; }
        public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    /** An iron rod along Z through the middle of one block (x=8, y=8, z=0..15). */
    private static Set<WireVoxel> ironRodZ() {
        Set<WireVoxel> s = new LinkedHashSet<>();
        for (int z = 0; z < 16; z++) s.add(WireVoxel.iron(8, 8, z));
        return s;
    }

    /**
     * A realistic connected coil around the (8,8,*) Z rod: {@code turns} planar square rings (radius 2,
     * face-adjacent cells) stacked up the rod and joined by single vertical steps — exactly the shape a
     * player lays, where every pixel touches the next (unlike a sampled mathematical helix, which has
     * gaps and would fragment into disconnected runs).
     */
    private static Set<WireVoxel> coilZ(int turns) {
        // One square ring at Chebyshev radius 2 around (8,8), cells in traversal order (face-adjacent).
        int[][] ring = {
                {6,10},{7,10},{8,10},{9,10},{10,10},
                {10,9},{10,8},{10,7},{10,6},
                {9,6},{8,6},{7,6},{6,6},
                {6,7},{6,8},{6,9}
        };
        Set<WireVoxel> s = new LinkedHashSet<>();
        for (int t = 0; t < turns; t++) {
            int z = 2 + t * 4;                 // rings spaced up the rod
            for (int[] xy : ring) s.add(WireVoxel.wire(xy[0], xy[1], z));
            // Vertical connector to the next ring's starting cell keeps the whole coil one run.
            if (t < turns - 1) {
                for (int zz = z; zz <= z + 4; zz++) s.add(WireVoxel.wire(6, 10, zz));
            }
        }
        return s;
    }

    @Test
    void ironRunBecomesACoreAlongItsAxis() {
        Host host = new Host(new BlockPos(0, 0, 0), ironRodZ());
        MagneticModel m = MagneticAssembler.assemble(List.of(host));
        assertTrue(m.hasCore(), "an iron run forms a core");
        assertEquals(1, m.cores().size());
        MagneticCore core = m.cores().get(0);
        assertEquals(1.0, Math.abs(core.axisDirZ()), 1e-9, "axis points along the rod (Z)");
        assertTrue(core.lengthM() > core.crossSectionM2(), "a rod is longer than it is thick");
    }

    @Test
    void wireSpiralingAroundIronBecomesAWinding() {
        Set<WireVoxel> all = new LinkedHashSet<>(ironRodZ());
        all.addAll(coilZ(3));
        // Two radial leads out of the first/last ring — a coil with somewhere for current to enter
        // and leave. (A coil with NO leads carries no current and is deliberately NOT lumped: the
        // old lead-less fallback used to excise arbitrary cells from live wiring.)
        for (int x = 5; x >= 3; x--) { all.add(WireVoxel.wire(x, 10, 2)); }
        for (int x = 5; x >= 3; x--) { all.add(WireVoxel.wire(x, 10, 10)); }
        Host host = new Host(new BlockPos(0, 0, 0), all);

        MagneticModel m = MagneticAssembler.assemble(List.of(host));
        assertTrue(m.hasWinding(), "wire wrapping the rod forms a winding");
        double turns = Math.abs(m.windings().get(0).turns());
        assertTrue(turns >= 2.0, "detects roughly the number of wraps laid (got " + turns + ")");
        assertFalse(m.interiorCells().isEmpty(), "coil interior cells are marked for circuit exclusion");
    }

    /**
     * Regression for the grid-killer: a coil-shaped run with NO leads (nowhere to attach) must NOT
     * be lumped — its "interior" must stay ordinary conducting wire. The old fallback picked
     * arbitrary path extremes as terminals and excised everything between them, severing whatever
     * power line happened to pass nearby.
     */
    @Test
    void leadlessCoilIsNotLumpedAndNeverExcised() {
        Set<WireVoxel> all = new LinkedHashSet<>(ironRodZ());
        all.addAll(coilZ(3)); // no leads anywhere
        Host host = new Host(new BlockPos(0, 0, 0), all);

        MagneticModel m = MagneticAssembler.assemble(List.of(host));
        assertFalse(m.hasWinding(), "a lead-less run is not treated as a lumped coil");
        assertTrue(m.interiorCells().isEmpty(), "nothing may be excised without a valid coil");
    }

    /**
     * Regression: a coil whose two leads run out past the core must keep those leads in the copper
     * circuit and terminate the winding at the lead-attach cells — not excise them. The old code
     * picked the axially-extreme wrap cells as terminals and marked the middle of the wire interior,
     * orphaning the leads (a physically-connected grid the solver couldn't see).
     */
    @Test
    void coilLeadsStayInTheCircuit() {
        Set<WireVoxel> all = new LinkedHashSet<>(ironRodZ());
        all.addAll(coilZ(3));
        // Two leads running out to the block edge (well off-axis, so they count as leads not wrap):
        // one from the first ring's start cell (6,10,2), one from the last ring's start cell (6,10,10).
        long leadA = -1, leadB = -1;
        for (int x = 5; x >= 0; x--) { all.add(WireVoxel.wire(x, 10, 2));  if (x == 0) leadA = key(0, 0, 0, x, 10, 2); }
        for (int x = 5; x >= 0; x--) { all.add(WireVoxel.wire(x, 10, 10)); if (x == 0) leadB = key(0, 0, 0, x, 10, 10); }
        Host host = new Host(new BlockPos(0, 0, 0), all);

        MagneticModel m = MagneticAssembler.assemble(List.of(host));
        assertTrue(m.hasWinding(), "still detects the winding with leads attached");
        Winding w = m.windings().get(0);

        // The lead tip cells must never be excised — else the leads float off the circuit.
        assertFalse(m.interiorCells().contains(leadA), "lead A tip stays in the copper circuit");
        assertFalse(m.interiorCells().contains(leadB), "lead B tip stays in the copper circuit");
        // Every clearly off-axis lead cell survives (x=4,5 hug the core and legitimately count as wrap).
        for (int x = 0; x <= 3; x++) {
            assertFalse(m.interiorCells().contains(key(0, 0, 0, x, 10, 2)),  "lead A cell x=" + x + " survives");
            assertFalse(m.interiorCells().contains(key(0, 0, 0, x, 10, 10)), "lead B cell x=" + x + " survives");
        }
        // Terminals are distinct wrap cells (the lead-attach points), not interior.
        assertFalse(m.interiorCells().contains(w.keyA()), "terminal A is not excised");
        assertFalse(m.interiorCells().contains(w.keyB()), "terminal B is not excised");
    }

    private static long key(int bx, int by, int bz, int vx, int vy, int vz) {
        return com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler.cellKey(
                new BlockPos(bx, by, bz).toLong(), vx, vy, vz);
    }

    @Test
    void adjacentInsulatedStrandsDoNotBecomeAWinding() {
        // The same geometric ring as a coil, but every strand is electrically insulated from its
        // neighbours. Contact-aware discovery must treat them as many one-cell fragments, not as a
        // winding — otherwise tightly packed independent traces could create phantom magnets.
        Set<WireVoxel> all = new LinkedHashSet<>(ironRodZ());
        int[][] ring = {{6,10},{7,10},{8,10},{9,10},{10,10},{10,9},{10,8},{10,7},
                        {10,6},{9,6},{8,6},{7,6},{6,6},{6,7},{6,8},{6,9}};
        for (int[] xy : ring) all.add(WireVoxel.isolatedWire(xy[0], xy[1], 8));
        Host host = new Host(BlockPos.ORIGIN, all);

        MagneticModel model = MagneticAssembler.assemble(List.of(host));
        assertTrue(model.windings().isEmpty(), "touching insulated strands are not a copper winding");
    }

    @Test
    void wireNotTouchingIronIsNotAWinding() {
        // A straight wire run far from the rod (edge of the block) — no wrap.
        Set<WireVoxel> all = new LinkedHashSet<>(ironRodZ());
        for (int z = 0; z < 16; z++) all.add(WireVoxel.wire(0, 0, z));
        Host host = new Host(new BlockPos(0, 0, 0), all);

        MagneticModel m = MagneticAssembler.assemble(List.of(host));
        assertTrue(m.hasCore(), "still has the core");
        assertTrue(m.windings().isEmpty(), "a straight run alongside the rod is not a coil");
    }
}

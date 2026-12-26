package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Плотная намотка: the TIGHT hand-wound turn is the 8-voxel octagon hugging a 1×1 rod (the whole
 * 3×3 shell minus the centre). It is face-connected, every voxel touches the core, and the real
 * detection pipeline resolves it as ~0.875 of a turn at HALF the wire cost of the old radius-2
 * ring. Also pinned: the 4-voxel diamond (diagonal-only "ring") is NOT a winding, and a lead-less
 * coil is never lumped (the grid-killer regression).
 */
class TightWindingTest {

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    private static Set<WireVoxel> rodZ() {
        Set<WireVoxel> s = new LinkedHashSet<>();
        for (int z = 0; z < 16; z++) s.add(WireVoxel.iron(8, 8, z));
        return s;
    }

    /** The 8 cells of the 3×3 shell around (8,8) at slice {@code z}, in face-connected cycle order. */
    private static final int[][] OCTAGON = {
            {7,7},{8,7},{9,7},{9,8},{9,9},{8,9},{7,9},{7,8}
    };

    /** Mutable voxel builder accumulating reciprocal contacts per cell. */
    private static final class Strand {
        private final Map<String, WireVoxel> byKey = new HashMap<>();

        void cell(int x, int y, int z) {
            byKey.computeIfAbsent(x + "," + y + "," + z,
                    k -> WireVoxel.wire(x, y, z));
        }

        void join(int[] a, int[] b) {
            EnumFacing f = facing(a, b);
            cell(a[0], a[1], 8);
            cell(b[0], b[1], 8);
            byKey.put(key(a), byKey.get(key(a)).withContact(f));
            byKey.put(key(b), byKey.get(key(b)).withContact(f.getOpposite()));
        }

        Set<WireVoxel> build() { return new LinkedHashSet<>(byKey.values()); }

        private static String key(int[] c) { return c[0] + "," + c[1] + ",8"; }

        private static EnumFacing facing(int[] a, int[] b) {
            int dx = b[0] - a[0], dy = b[1] - a[1];
            if (dx == 1) return EnumFacing.EAST;
            if (dx == -1) return EnumFacing.WEST;
            return dy == 1 ? EnumFacing.SOUTH : EnumFacing.NORTH;
        }
    }

    /** The full fixture: iron rod + one tight octagon turn + two radial leads out west. */
    private static Set<WireVoxel> tightCoilFixture() {
        Strand s = new Strand();
        for (int i = 0; i < OCTAGON.length - 1; i++) s.join(OCTAGON[i], OCTAGON[i + 1]); // open ring
        // Radial leads (constant angle → no winding-number effect) out of the two chain ends.
        int[][] leadsA = {{6,7},{5,7},{4,7},{3,7}};
        int[][] leadsB = {{6,8},{5,8},{4,8},{3,8}};
        s.join(OCTAGON[0], leadsA[0]);
        for (int i = 1; i < leadsA.length; i++) s.join(leadsA[i - 1], leadsA[i]);
        s.join(OCTAGON[OCTAGON.length - 1], leadsB[0]);
        for (int i = 1; i < leadsB.length; i++) s.join(leadsB[i - 1], leadsB[i]);

        Set<WireVoxel> all = new LinkedHashSet<>(rodZ());
        all.addAll(s.build());
        return all;
    }

    @Test
    void tightOctagonIsDetectedAsNearlyAFullTurn() {
        MagneticModel model = MagneticAssembler.assemble(
                List.of(new Host(BlockPos.ORIGIN, tightCoilFixture())));
        assertTrue(model.hasCore());
        assertEquals(1, model.windings().size(), "the tight octagon IS a winding");
        double turns = Math.abs(model.windings().get(0).turns());
        assertTrue(turns >= 0.75 && turns <= 1.0,
                "one tight octagon ≈ one full turn (got " + turns + ")");

        // Interior excision applies to the tight geometry too.
        assertFalse(model.interiorCells().isEmpty(), "tight coil interior is excluded from copper");
    }

    @Test
    void leadlessTightOctagonIsNotLumped() {
        // Same geometry but NO leads: must stay plain wire (grid-killer regression).
        Strand s = new Strand();
        for (int i = 0; i < OCTAGON.length - 1; i++) s.join(OCTAGON[i], OCTAGON[i + 1]);
        Set<WireVoxel> all = new LinkedHashSet<>(rodZ());
        all.addAll(s.build());

        MagneticModel model = MagneticAssembler.assemble(List.of(new Host(BlockPos.ORIGIN, all)));
        assertFalse(model.hasWinding(), "a lead-less coil is not lumped");
        assertTrue(model.interiorCells().isEmpty(), "nothing excised without a valid coil");
    }

    @Test
    void diamondIsNotAWinding() {
        Set<WireVoxel> all = new LinkedHashSet<>(rodZ());
        for (int[] c : new int[][]{{7,8},{8,9},{9,8},{8,7}}) {
            all.add(WireVoxel.wire(c[0], c[1], 8)); // diagonal neighbours only — no face adjacency
        }
        MagneticModel model = MagneticAssembler.assemble(List.of(new Host(BlockPos.ORIGIN, all)));
        assertFalse(model.hasWinding(),
                "the 4-cell diamond fragments into isolated runs — not a coil");
    }

    /** Cost documentation test: the tight turn is half the wire of the radius-2 fixture ring. */
    @Test
    void tightTurnCostsHalfTheRadiusTwoRing() {
        int radiusTwoRingCells = 16;
        assertEquals(radiusTwoRingCells / 2.0, OCTAGON.length * 1.0, 0.0,
                "8 voxels vs 16 voxels per turn");
        double perTurnMeters = OCTAGON.length * com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial.VOXEL_SIZE_M;
        assertEquals(0.5, perTurnMeters, 1e-12, "a tight turn costs half a metre of wire");
    }
}

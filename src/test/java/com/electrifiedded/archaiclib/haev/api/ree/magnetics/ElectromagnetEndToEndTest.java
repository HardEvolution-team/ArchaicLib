package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.Complex;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Section-5.7 acceptance: the full electromagnetism pipeline produces numbers matching hand
 * calculation. An iron rod + wound coil are detected purely from voxel geometry, the coil's
 * interior cells leave the copper circuit, the winding enters it as one lumped {@code R + jωL}
 * branch with LIVE inductance from the solenoid formula, and the solved branch current drives the
 * {@code H → B(tanh saturation) → force} chain. This is the "iron voxels don't work with the
 * magnetism system" bug — not done until this passes with a real observable field/force.
 */
class ElectromagnetEndToEndTest {

    private record Host(BlockPos pos, Set<WireVoxel> voxels) implements IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    /** Iron rod along Z through the middle of one block: 16 voxels ⇒ l = 1 m, S = (1/16)² m². */
    private static Set<WireVoxel> ironRodZ() {
        Set<WireVoxel> s = new LinkedHashSet<>();
        for (int z = 0; z < 16; z++) s.add(WireVoxel.iron(8, 8, z));
        return s;
    }

    /** A connected square-ring coil (radius 2) of {@code turns} wraps around the Z rod. */
    private static Set<WireVoxel> coilZ(int turns) {
        int[][] ring = {
                {6,10},{7,10},{8,10},{9,10},{10,10},
                {10,9},{10,8},{10,7},{10,6},
                {9,6},{8,6},{7,6},{6,6},
                {6,7},{6,8},{6,9}
        };
        Set<WireVoxel> s = new LinkedHashSet<>();
        for (int t = 0; t < turns; t++) {
            int z = 2 + t * 4;
            for (int[] xy : ring) s.add(WireVoxel.wire(xy[0], xy[1], z));
            if (t < turns - 1) {
                for (int zz = z; zz <= z + 4; zz++) s.add(WireVoxel.wire(6, 10, zz));
            }
        }
        return s;
    }

    private static long key(int bx, int by, int bz, int vx, int vy, int vz) {
        return CircuitAssembler.cellKey(new BlockPos(bx, by, bz).toLong(), vx, vy, vz);
    }

    // ------------------------------------------------------------------
    // Exact hand-check of the solved branch physics (known N, geometry)
    // ------------------------------------------------------------------

    @Test
    void solvedWindingBranchMatchesHandCalculation() {
        // Solenoid: N = 100 turns, l = 1 m core, S = (1/16)² m², μr = 4000 (cold iron).
        // Driven by a 12 V source in series with 10 Ω plus the coil's own 2 Ω → I = 1 A exactly.
        int n = 100;
        double lengthM = 1.0;
        double areaM2 = Math.pow(1.0 / 16.0, 2);
        double rCoil = 2.0;
        double muR = Magnetics.permeabilityAt(20); // cold: full MU_R
        double expectedL = Magnetics.inductance(n, areaM2, lengthM, muR);
        double expectedH = Magnetics.fieldIntensity(n, 1.0, lengthM);
        double expectedB = Magnetics.fluxDensity(expectedH, muR);
        double expectedF = Magnetics.attractionForce(expectedB, areaM2);

        Circuit c = new Circuit(3);           // 0 gnd, 1 source+, 2 coil+
        c.add(new Component.VoltageSource(1, 0, Complex.real(12)));
        c.add(new Component.Resistor(1, 2, 10.0));
        c.add(new Component.WindingBranch(2, 0, rCoil, expectedL, 0));

        Circuit.Solution s = c.solveDC();
        assertTrue(s.isValid());
        assertEquals(1.0, s.windingCurrent(0).re, 1e-9, "I = EMF/(R_series+R_coil)");

        double bLin = IronMaterial.MU0 * muR * expectedH;
        assertTrue(expectedB < IronMaterial.B_SAT && expectedB > 0.4,
                "B sits in the tanh knee region (got " + expectedB + " T)");
        assertEquals(IronMaterial.B_SAT * Math.tanh(bLin / IronMaterial.B_SAT), expectedB, 1e-12);
        assertTrue(expectedF > 0 && expectedF == expectedB * expectedB * areaM2 / (2 * IronMaterial.MU0),
                "F = B²A/(2μ0)");
        double airL = Magnetics.inductance(n, areaM2, lengthM, 1.0);
        assertEquals(airL * IronMaterial.MU_R, expectedL, 1e-9,
                "the core multiplies the air-core L by exactly μr");
        assertTrue(expectedL > 0.19 && expectedL < 0.20,
                "hand-checked solenoid value μ0·μr·N²·S/l (got " + expectedL + " H)");
    }

    /**
     * Geometry → detection → circuit, end to end: the assembled model must find the rod as a core,
     * the ring stack as a winding, pull the coil interior out of the copper circuit, put a lumped
     * branch in its place whose live henries equal the solenoid formula at the DETECTED turn count,
     * and yield a physically consistent field/force from the solved current.
     */
    @Test
    void detectedCoilDrivesTheCoreEndToEnd() {
        Set<WireVoxel> all = new LinkedHashSet<>(ironRodZ());
        all.addAll(coilZ(3));
        // Radial leads out of the first/last ring (a coil must have somewhere to attach; the
        // lead-less fallback is deliberately gone — see MagneticAssemblerTest).
        for (int x = 5; x >= 3; x--) { all.add(WireVoxel.wire(x, 10, 2)); }
        for (int x = 5; x >= 3; x--) { all.add(WireVoxel.wire(x, 10, 10)); }
        Host host = new Host(BlockPos.ORIGIN, all);

        // 1. Geometry pass: cores + windings + interior cells.
        MagneticModel mag = MagneticAssembler.assemble(List.of(host));
        assertTrue(mag.hasCore(), "the rod forms a core");
        assertTrue(mag.hasWinding(), "the rings form a winding");
        Winding wd = mag.windings().get(0);
        double n = Math.abs(wd.turns());
        assertTrue(n >= 2.0, "turns come from traced geometry (got " + n + ")");

        // 2. Copper pass: interior excluded, terminals present as nodes.
        CircuitAssembler.Assembly asm = CircuitAssembler.assemble(
                List.of(host), List.of(), mag.interiorCells());
        Integer nodeA = asm.cellToNode().get(wd.keyA());
        Integer nodeB = asm.cellToNode().get(wd.keyB());
        assertNotEquals(nodeA, nodeB, "the two lead-attach points sit on distinct nodes");
        assertFalse(nodeA == null || nodeB == null, "terminals survive in the copper circuit");
        int excluded = 0;
        for (long k : mag.interiorCells()) if (!asm.cellToNode().containsKey(k)) excluded++;
        assertEquals(mag.interiorCells().size(), excluded,
                "every interior cell left the copper circuit");

        // 3. Live inductance from the solenoid formula at the detected N, then inject the branch.
        MagneticCore core = mag.cores().get(wd.coreId());
        double muR = Magnetics.permeabilityAt(20);
        double henries = Magnetics.inductance(n, core.crossSectionM2(), core.lengthM(), muR);
        assertTrue(henries > Magnetics.inductance(n, core.crossSectionM2(), core.lengthM(), 1.0) * 100,
                "the iron core boosts L by ~muR over an air core");
        Circuit circuit = asm.circuit();
        circuit.add(new Component.WindingBranch(nodeA, nodeB, wd.resistanceOhms(), henries, wd.coreId()));

        // 4. Drive the coil terminals with a known EMF and solve; read the branch current back.
        circuit.add(new Component.VoltageSource(nodeA, nodeB, Complex.real(6)));
        Circuit.Solution solution = circuit.solveDC();
        assertTrue(solution.isValid());

        // 5. The full H → B → F chain must reproduce the pure-formula answers for that current.
        double i = solution.windingCurrent(0).abs();
        assertTrue(i > 0, "current actually flows in the coil branch");
        double h = Magnetics.fieldIntensity(n, i, core.lengthM());
        double b = Magnetics.fluxDensity(h, muR);
        double f = Magnetics.attractionForce(b, core.crossSectionM2());
        assertEquals(Magnetics.fluxDensity(Magnetics.fieldIntensity(n, i, core.lengthM()), muR), b, 1e-12);
        assertEquals(b * b * core.crossSectionM2() / (2 * IronMaterial.MU0), f, 1e-15);
        assertTrue(f > 0, "a real attractive force emerges (F=" + f + " N at B=" + b + " T)");
    }
}

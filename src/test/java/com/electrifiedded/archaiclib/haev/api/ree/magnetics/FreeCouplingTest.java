package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import com.electrifiedded.archaiclib.haev.api.ree.arc.ArcMedium;
import com.electrifiedded.archaiclib.haev.api.ree.arc.ArcPhysics;
import com.electrifiedded.archaiclib.haev.api.ree.arc.Discharges;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Coils that nobody told what they are: closed frames, air coupling, single pulses, flames, big networks. */
class FreeCouplingTest {
    private record Host(BlockPos wirePos, Set<WireVoxel> wireVoxels) implements IWireHost {}

    /** A wire strand through the given cells (face neighbours), touching only along its own course. */
    private static void strand(Map<Long, Integer> masks, List<int[]> cells) {
        for (int i = 0; i < cells.size(); i++) {
            int mask = 0;
            for (int j : new int[]{i - 1, i + 1}) {
                if (j < 0 || j >= cells.size()) continue;
                int[] a = cells.get(i), b = cells.get(j);
                mask |= 1 << EnumFacing.getFacingFromVector(b[0] - a[0], b[1] - a[1], b[2] - a[2]).getIndex();
            }
            masks.merge(MagneticAssembler.gkey(cells.get(i)[0], cells.get(i)[1], cells.get(i)[2]), mask, (x, y) -> x | y);
        }
    }

    /** Square helix around a vertical axis, one voxel per turn upwards. */
    private static List<int[]> helix(int cx, int y0, int cz, int r, int turns) {
        List<int[]> ring = new ArrayList<>(), out = new ArrayList<>();
        for (int i = -r; i < r; i++) ring.add(new int[]{cx + i, cz - r});
        for (int i = -r; i < r; i++) ring.add(new int[]{cx + r, cz + i});
        for (int i = r; i > -r; i--) ring.add(new int[]{cx + i, cz + r});
        for (int i = r; i > -r; i--) ring.add(new int[]{cx - r, cz + i});
        int n = ring.size();
        // Each turn starts straight above the cell the one below ended at.
        for (int t = 0, at = 0; t < turns; t++, at += n - 1) for (int k = 0; k < n; k++) {
            int[] c = ring.get((at + k) % n);
            out.add(new int[]{c[0], y0 + t, c[1]});
        }
        return out;
    }

    private static List<IWireHost> hosts(List<int[]> iron, List<List<int[]>> coils) {
        Map<BlockPos, Set<WireVoxel>> by = new HashMap<>();
        for (int[] c : iron) by.computeIfAbsent(new BlockPos(c[0] >> 4, c[1] >> 4, c[2] >> 4), k -> new java.util.HashSet<>())
                .add(WireVoxel.iron(c[0] & 15, c[1] & 15, c[2] & 15));
        for (List<int[]> coil : coils) {
            Map<Long, Integer> m = new HashMap<>();
            strand(m, coil);
            for (int[] c : coil) by.computeIfAbsent(new BlockPos(c[0] >> 4, c[1] >> 4, c[2] >> 4), k -> new java.util.HashSet<>())
                    .add(WireVoxel.fromPacked(WireVoxel.wire(c[0] & 15, c[1] & 15, c[2] & 15).packed(), m.get(MagneticAssembler.gkey(c[0], c[1], c[2]))));
        }
        List<IWireHost> out = new ArrayList<>();
        by.forEach((p, v) -> out.add(new Host(p, v)));
        return out;
    }

    /** Coupling signs go with the direction each wire is walked in. */
    private static double sameAxis(MagneticModel m) {
        return Math.signum(m.windings().get(0).shape().dir()[1] * m.windings().get(1).shape().dir()[1]);
    }

    private static List<int[]> frame() {
        List<int[]> iron = new ArrayList<>();
        for (int x = 0; x < 24; x++) for (int y = 0; y < 24; y++) for (int z = 0; z < 3; z++) {
            if (x < 3 || x > 20 || y < 3 || y > 20) iron.add(new int[]{x + 8, y + 8, z + 20});
        }
        return iron;
    }

    @Test
    void twoCoilsOnAClosedFrameAreATransformer() {
        MagneticModel m = MagneticAssembler.assemble(hosts(frame(),
                List.of(helix(9, 14, 21, 3, 4), helix(30, 14, 21, 3, 12))), Set.of());
        assertEquals(2, m.windings().size());
        Winding a = m.windings().get(0), b = m.windings().get(1);
        double t1 = Math.min(Math.abs(a.turns()), Math.abs(b.turns())), t2 = Math.max(Math.abs(a.turns()), Math.abs(b.turns()));
        assertEquals(4, t1, 0.3);
        assertEquals(12, t2, 0.6);
        assertTrue(a.coreId() >= 0 && a.coreId() == b.coreId());
        assertTrue(a.shape().closed());
        // Both wound the same way on opposite limbs: the flux goes up one and down the other.
        assertTrue(m.coupling()[0][1] * sameAxis(m) < -0.9, "k = " + m.coupling()[0][1]);
    }

    @Test
    void sameWayOnOneRodAdds() {
        List<int[]> rod = new ArrayList<>();
        for (int y = 0; y < 30; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) rod.add(new int[]{x + 20, y, z + 20});
        MagneticModel m = MagneticAssembler.assemble(hosts(rod, List.of(helix(21, 3, 21, 3, 5), helix(21, 15, 21, 3, 5))), Set.of());
        assertEquals(2, m.windings().size());
        assertTrue(m.coupling()[0][1] * sameAxis(m) > 0.9);
    }

    @Test
    void aPulseInASmallCoilKicksABiggerOneBesideIt() {
        // No iron, no common wire: a 3-turn coil inside the reach of a 12-turn one, axes in line.
        MagneticModel m = MagneticAssembler.assemble(hosts(List.of(), List.of(helix(20, 2, 20, 4, 3), helix(20, 7, 20, 5, 12))), Set.of());
        assertEquals(2, m.windings().size());
        double k = Math.abs(m.coupling()[0][1]);
        assertTrue(k > 0.05 && k < 0.7, "k = " + k);
        int small = Math.abs(m.windings().get(0).turns()) < 6 ? 0 : 1;
        Winding a = m.windings().get(small), b = m.windings().get(1 - small);
        double la = a.shape().airHenries(), lb = b.shape().airHenries();
        Circuit c = new Circuit(4);
        c.add(new Component.VoltageSource(1, 0, Waveform.dc(24)));
        c.add(new Component.Resistor(1, 2, 0.5));
        int ia = c.addComponent(new Component.WindingBranch(2, 0, a.resistanceOhms(), la, -1, 0));
        int far = c.newInternalNode();
        int ib = c.addComponent(new Component.WindingBranch(3, far, b.resistanceOhms(), lb, -1, 0));
        c.add(new Component.Resistor(3, far, 1000));
        c.couple(ia, ib, k * Math.sqrt(la * lb));
        c.tieIslands(1e7);
        Circuit.Solution on = c.solveTransient(1, 0.2, 0, null);
        assertTrue(on.isValid());
        assertTrue(on.voltagePeak(3, far) > 1, "edge gives a pulse: " + on.voltagePeak(3, far));
        assertTrue(on.voltageAcross(3, far) < 0.2 * on.voltagePeak(3, far), "and only a pulse");
        assertEquals(24 / (0.5 + a.resistanceOhms()), on.componentFinalState(ia), 0.5);
        // Steady current afterwards induces nothing.
        assertEquals(0, on.voltageAt(3, far, on.samples() - 1), 0.01);
    }

    @Test
    void aFlameHighBetweenTheRailsLightsTheGapThere() {
        List<Discharges.Exposed> cells = new ArrayList<>();
        for (int i = 0; i <= 40; i++) {
            double y = i / 32.0, half = 0.012 + 0.02 * y;
            cells.add(new Discharges.Exposed(i, 1, 1, -half, y, 0, 1, null));
            cells.add(new Discharges.Exposed(100 + i, 2, 2, half, y, 0, 2, null));
        }
        Discharges.Probe flame = new Discharges.Probe() {
            @Override public ArcMedium.Path path(double ax, double ay, double az, double bx, double by, double bz) {
                return ArcMedium.Path.air(Math.hypot(ax - bx, ay - by)).withAirScale(airScale(ax, ay, az, bx, by, bz));
            }
            @Override public boolean solid(double x, double y, double z) { return false; }
            @Override public double airScale(double ax, double ay, double az, double bx, double by, double bz) {
                return Math.abs((ay + by) / 2 - 0.8) < 0.1 ? 0.15 : 1;
            }
            @Override public double minAirScale() { return 0.15; }
        };
        double cold = ArcPhysics.rodGapBreakdown(0.016, ArcPhysics.ELECTRODE_RADIUS, ArcPhysics.P0, 20, 11);
        Discharges.Voltages v = (a, b) -> a == b ? 0 : a == 0 || b == 0 ? 0.35 * cold : 0.7 * cold;
        Discharges without = new Discharges();
        assertTrue(without.step(cells, k -> (int) k, v, Map.of(), Discharges.Air.STANDARD, Discharges.Probe.AIR, 0.2, new Random(1)).started().isEmpty());
        Discharges with = new Discharges();
        var r = with.step(cells, k -> (int) k, v, Map.of(), Discharges.Air.STANDARD, flame, 0.2, new Random(1));
        assertEquals(1, r.started().size());
        assertEquals(0.8, r.started().get(0).path[0][1], 0.12);
    }

    @Test
    void costFollowsTheNumberOfPartsNotItsCube() {
        long[] t = new long[2];
        for (int round = 0; round < 3; round++) for (int s = 0; s < 2; s++) {
            int n = s == 0 ? 150 : 1200;
            Circuit c = new Circuit(n + 1);
            c.add(new Component.VoltageSource(1, 0, Waveform.sine(230, 50)));
            for (int i = 1; i < n; i++) {
                c.add(new Component.Resistor(i, i + 1, 0.05));
                if (i % 7 == 0) c.add(new Component.Resistor(i, 0, 500));
                if (i % 40 == 0) c.add(new Component.Capacitor(i, 0, 1e-6));
                if (i > 20 && i % 20 == 0) c.add(new Component.Resistor(i, i - 19, 0.2));
            }
            long t0 = System.nanoTime();
            Circuit.Solution r = c.solveTransient(1, 0.2, 50, null);
            t[s] = System.nanoTime() - t0;
            assertTrue(r.isValid());
            assertEquals(0.2, r.simulatedSeconds(), 1e-6, "the whole window is simulated, n = " + n);
        }
        System.out.printf("[bench] 150 nodes %.1f ms, 1200 nodes %.1f ms%n", t[0] / 1e6, t[1] / 1e6);
        assertTrue(t[1] < 150_000_000L);
    }

    @Test
    void searchStaysCheapOnABigBareNetwork() {
        List<Discharges.Exposed> cells = new ArrayList<>();
        for (int i = 0; i < 2000; i++) cells.add(new Discharges.Exposed(i, i, i % 100, (i % 50) * 0.3, (i / 500) * 0.3, (i / 50 % 10) * 0.3, 1 + i % 100, null));
        Discharges.Voltages v = (a, b) -> Math.abs(a - b) * 80.0;
        Discharges d = new Discharges();
        long best = Long.MAX_VALUE;
        for (int q = 0; q < 15; q++) {
            long t0 = System.nanoTime();
            d.step(cells, k -> 1 + (int) k % 100, v, Map.of(), Discharges.Air.STANDARD, Discharges.Probe.AIR, 0.2, new Random(1));
            best = Math.min(best, System.nanoTime() - t0);
        }
        System.out.printf("[bench] discharge search, 2000 points, 100 nodes: %.1f ms%n", best / 1e6);
        assertTrue(best < 60_000_000L);
    }
}

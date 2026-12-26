package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.wire.SpanRouter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Wires laid through the world wrap the blocks in their way instead of passing through them. */
class SpanRouterTest {

    /** Unit blocks at integer cells; {@code cells} lists solid blocks. */
    private static SpanRouter.Solid blocks(int[]... cells) {
        return (x, y, z) -> {
            int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
            if (by < 0) return true; // the ground
            for (int[] c : cells) if (c[0] == bx && c[1] == by && c[2] == bz) return true;
            return false;
        };
    }

    private static void assertAllClear(List<double[]> r, SpanRouter.Solid s) {
        for (int i = 1; i < r.size(); i++) {
            double[] p = r.get(i - 1), q = r.get(i);
            for (int k = 1; k < 200; k++) {
                double t = k / 200.0;
                double x = p[0] + (q[0] - p[0]) * t, y = p[1] + (q[1] - p[1]) * t, z = p[2] + (q[2] - p[2]) * t;
                assertFalse(s.at(x, y, z), "segment " + i + " passes through a block at " + x + "," + y + "," + z);
            }
        }
    }

    @Test
    void straightWhenNothingIsInTheWay() {
        List<double[]> r = SpanRouter.route(new double[]{0.5, 1.5, 0.5}, new double[]{4.5, 2.5, 0.5}, blocks());
        assertEquals(2, r.size());
    }

    @Test
    void wrapsOverAWall() {
        // A wall two blocks high and wide in z; ends on the ground on either side.
        int[][] wall = new int[10][];
        int n = 0;
        for (int y = 0; y < 2; y++) for (int z = -2; z <= 2; z++) wall[n++] = new int[]{2, y, z};
        SpanRouter.Solid s = blocks(wall);
        double[] a = {0.5, 0.012, 0.5}, b = {4.5, 0.012, 0.5};
        List<double[]> r = SpanRouter.route(a, b, s);
        assertNotNull(r);
        assertTrue(r.size() >= 3, "it bends");
        assertAllClear(r, s);
        double top = r.stream().mapToDouble(p -> p[1]).max().orElse(0);
        assertTrue(top > 2.0 && top < 2.25, "hugs the top edge: " + top);
        // Taut: hardly longer than the two straight legs over the wall edges.
        double ideal = 2 * Math.hypot(1.5, 2.0) + 1.0;
        assertTrue(SpanRouter.length(r) < ideal * 1.08, "length " + SpanRouter.length(r) + " vs " + ideal);
    }

    @Test
    void goesAroundAPillar() {
        SpanRouter.Solid s = blocks(new int[]{2, 0, 0}, new int[]{2, 1, 0}, new int[]{2, 2, 0}, new int[]{2, 3, 0});
        double[] a = {0.5, 1.5, 0.5}, b = {4.5, 1.5, 0.5};
        List<double[]> r = SpanRouter.route(a, b, s);
        assertNotNull(r);
        assertAllClear(r, s);
        assertTrue(SpanRouter.length(r) < 4.0 + 1.2, "short way round: " + SpanRouter.length(r));
    }

    @Test
    void sealedBoxHasNoRoute() {
        int[][] shell = new int[26][];
        int n = 0;
        for (int x = -1; x <= 1; x++) for (int y = 1; y <= 3; y++) for (int z = -1; z <= 1; z++) {
            if (x == 0 && y == 2 && z == 0) continue;
            shell[n++] = new int[]{x, y, z};
        }
        assertNull(SpanRouter.route(new double[]{0.5, 2.5, 0.5}, new double[]{6.5, 2.5, 0.5}, blocks(shell)));
    }
}

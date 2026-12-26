package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireRouter;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the pure voxel path-finder ({@link WireRouter}) behind the auto-routing wire tool: that it
 * finds a shortest 6-connected run between two cells, that it treats occupied cells as walls so
 * routes never cross existing wiring, and that it fails cleanly when no route exists.
 */
class WireRouterTest {

    private static String key(int x, int y, int z) { return x + "," + y + "," + z; }

    /** A grid where a fixed set of cells are blocked (occupied), everything else free. */
    private static WireRouter.Grid blocking(Set<String> blocked) {
        return (x, y, z) -> !blocked.contains(key(x, y, z));
    }

    @Test
    void straightLineIsShortest() {
        // Two cells 5 apart on X with nothing between: path is the 6 inclusive cells, length 6.
        List<int[]> path = WireRouter.route(new int[]{0, 0, 0}, new int[]{5, 0, 0},
                blocking(Set.of()), 100_000);
        assertEquals(6, path.size(), "straight run is start..end inclusive");
        assertArrayEqualsAt(path, 0, 0, 0, 0);
        assertArrayEqualsAt(path, 5, 5, 0, 0);
        // Manhattan-minimal: no cell repeats and each step moves one voxel.
        for (int i = 1; i < path.size(); i++) {
            int d = Math.abs(path.get(i)[0] - path.get(i - 1)[0])
                  + Math.abs(path.get(i)[1] - path.get(i - 1)[1])
                  + Math.abs(path.get(i)[2] - path.get(i - 1)[2]);
            assertEquals(1, d, "each step is one voxel");
        }
    }

    @Test
    void routesAroundBlockedCells() {
        // Wall the direct X corridor at x=1..3 on the z=0 row; the router must detour (e.g. via z=1)
        // and never step onto a blocked cell.
        Set<String> blocked = new HashSet<>();
        for (int x = 1; x <= 3; x++) blocked.add(key(x, 0, 0));

        List<int[]> path = WireRouter.route(new int[]{0, 0, 0}, new int[]{4, 0, 0},
                blocking(blocked), 100_000);
        assertFalse(path.isEmpty(), "a detour exists");
        for (int[] c : path) {
            assertFalse(blocked.contains(key(c[0], c[1], c[2])), "route never crosses a blocked cell");
        }
        assertArrayEqualsAt(path, 0, 0, 0, 0);
        assertArrayEqualsAt(path, path.size() - 1, 4, 0, 0);
    }

    @Test
    void noRouteWhenFullyWalled() {
        // Box the start in on all 6 sides within a tight margin: no path out.
        Set<String> blocked = new HashSet<>();
        blocked.add(key(1, 0, 0)); blocked.add(key(-1, 0, 0));
        blocked.add(key(0, 1, 0)); blocked.add(key(0, -1, 0));
        blocked.add(key(0, 0, 1)); blocked.add(key(0, 0, -1));
        List<int[]> path = WireRouter.route(new int[]{0, 0, 0}, new int[]{3, 0, 0},
                blocking(blocked), 100_000);
        assertTrue(path.isEmpty(), "fully walled start yields no route");
    }

    @Test
    void longStraightRunHasNoRadiusLimit() {
        // A* heads straight for the goal, so a very long run (5000 voxels) is found in ~length
        // node-pops, not length³ — proving there is no bounding-box radius cap.
        List<int[]> path = WireRouter.route(new int[]{0, 0, 0}, new int[]{5000, 0, 0},
                blocking(Set.of()), 50_000);
        assertEquals(5001, path.size(), "a 5000-voxel straight run is found end to end");
    }

    private static void assertArrayEqualsAt(List<int[]> path, int idx, int x, int y, int z) {
        int[] c = path.get(idx);
        assertTrue(c[0] == x && c[1] == y && c[2] == z,
                "cell " + idx + " = [" + c[0] + "," + c[1] + "," + c[2] + "] expected [" + x + "," + y + "," + z + "]");
    }
}

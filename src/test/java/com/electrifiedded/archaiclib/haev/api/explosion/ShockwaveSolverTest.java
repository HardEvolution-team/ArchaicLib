package com.electrifiedded.archaiclib.haev.api.explosion;

import com.electrifiedded.archaiclib.haev.api.explosion.solver.PressureModel;
import com.electrifiedded.archaiclib.haev.api.explosion.solver.ShockwaveSolver;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ForkJoinPool;

import static org.junit.jupiter.api.Assertions.*;

class ShockwaveSolverTest {
    private static ShockwaveSolver solve(int nx, int ny, int nz, float[] resistance, float radius,
                                         int x, int y, int z, int workers) {
        ShockwaveSolver solver = new ShockwaveSolver(nx, ny, nz, resistance, PressureModel.of(radius, 1));
        try (ForkJoinPool pool = new ForkJoinPool(workers)) { solver.solve(x, y, z, pool); }
        return solver;
    }

    @Test void waveDiffractsAroundBedrockWall() {
        int n = 49, mid = n / 2;
        float[] resistance = new float[n * n * n];
        // Finite wall: no direct path, but both its top and its sides are open.
        for (int y = 8; y <= 40; y++) for (int z = 8; z <= 40; z++)
            resistance[24 + n * (z + n * y)] = ShockwaveSolver.WALL;
        ShockwaveSolver wall = solve(n, n, n, resistance, 60, 12, mid, mid, 4);
        ShockwaveSolver air = solve(n, n, n, new float[resistance.length], 60, 12, mid, mid, 1);
        int behind = wall.index(36, mid, mid);
        assertTrue(wall.pressure(behind) > 0, "The wave must reach the shadow by a detour");
        assertTrue(wall.pressure(behind) < air.pressure(behind));
        assertTrue(wall.cost(behind) > air.cost(behind));
        assertEquals(Float.POSITIVE_INFINITY, wall.cost(wall.index(24, mid, mid)));
    }

    @Test void craterIsShallowerThanAirRadius() {
        int nx = 81, ny = 65, nz = 17, sx = 40, surface = 40, sz = 8;
        float[] resistance = new float[nx * ny * nz];
        for (int y = 0; y < surface; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++)
            resistance[x + nx * (z + nz * y)] = 6;
        ShockwaveSolver solver = solve(nx, ny, nz, resistance, 32, sx, surface, sz, 4);
        int depth = 0, airRadius = 0;
        for (int y = surface - 1; y >= 0; y--) if (solver.pressure(solver.index(sx, y, sz)) > 6) depth = surface - y;
        for (int x = sx + 1; x < nx; x++) if (solver.pressure(solver.index(x, surface + 1, sz)) > 0) airRadius = x - sx;
        assertTrue(depth > 0, "Charge must excavate the surface");
        assertTrue(depth < airRadius, "Ground absorbs the wave before the air front ends");
    }

    @Test void parallelAndSingleThreadedCostsAreIdentical() {
        int nx = 43, ny = 35, nz = 39;
        float[] resistance = new float[nx * ny * nz];
        for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
            int i = x + nx * (z + nz * y);
            resistance[i] = y < 12 ? 6 : ((x * 31 + y * 7 + z * 13) % 17 == 0 ? 30 : 0);
            if (x == 22 && y > 5 && y < 28 && z > 5 && z < 32) resistance[i] = ShockwaveSolver.WALL;
        }
        ShockwaveSolver serial = solve(nx, ny, nz, resistance, 50, 8, 18, 19, 1);
        for (int run = 0; run < 3; run++) {
            ShockwaveSolver parallel = solve(nx, ny, nz, resistance, 50, 8, 18, 19, 4);
            assertArrayEquals(serial.costs(), parallel.costs(), "Scheduling must not change propagation");
            for (int i = 0; i < resistance.length; i++) assertEquals(serial.pressure(i), parallel.pressure(i));
        }
    }
}

package com.electrifiedded.archaiclib.flux.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SourceBudgetTest {
    private double grid, neighbours;

    /** Runs a source of 32 per tick with a grid and neighbours that want this much per tick. */
    private void run(int ticks, double gridWants, double neighboursWant, boolean gridExists) {
        grid = neighbours = 0;
        SourceBudget b = new SourceBudget();
        double amount = 0;
        for (int i = 0; i < ticks; i++) {
            neighbours += Math.min(neighboursWant, b.settle(amount));
            if (!b.gridFirst(32)) {
                double taken = Math.min(neighboursWant, 32);
                neighbours += taken;
                if (taken > 0) b.leave(32 - taken);
            }
            if (!gridExists) continue;
            amount = b.clip(32);
            double used = Math.min(gridWants, amount);
            grid += used;
            amount -= used;
        }
    }

    @Test void hungrySidesShareTheSource() {
        run(1000, 1000, 1000, true);
        assertEquals(grid, neighbours, 64);
        assertEquals(32_000, grid + neighbours, 64);
    }

    @Test void neighboursGetEverythingWhenTheGridIsIdle() {
        run(1000, 0, 1000, true);
        assertEquals(32_000, neighbours, 32);
        run(1000, 0, 1000, false);
        assertEquals(32_000, neighbours, 32);
    }

    @Test void gridGetsEverythingWhenNeighboursAreFull() {
        run(1000, 1000, 0, true);
        assertEquals(32_000, grid);
    }

    @Test void neverMoreThanTheSourceMayEmit() {
        for (double g = 0; g <= 40; g += 4) for (double n = 0; n <= 40; n += 4) {
            run(500, g, n, true);
            assertTrue(grid + neighbours <= 32 * 500, g + "/" + n);
        }
    }
}

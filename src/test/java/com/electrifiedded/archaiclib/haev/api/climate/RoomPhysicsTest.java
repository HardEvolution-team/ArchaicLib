package com.electrifiedded.archaiclib.haev.api.climate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Physics of the lumped room: wall conduction, Newton cooling, flood-fill boundaries. */
class RoomPhysicsTest {

    @Test
    void steadyWallLossIsKATOverD() {
        double k = 1.7, a = 12.0, d = 0.5, dT = 25.0;
        assertEquals(k * a * dT / d, RoomModel.conductionWatts(k, a, d, dT), 1e-9);
        // Without surface films the face conductance is exactly kA/d.
        double g = RoomModel.faceConductance(k, d, a, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
        assertEquals(k * a / d, g, 1e-9);
        // And the room loses g·ΔT at steady state: equilibrium with Q = g·ΔT is exactly ΔT above outside.
        assertEquals(-5 + dT, RoomModel.equilibrium(-5, g * dT, g), 1e-9);
    }

    @Test
    void filmsOnlyEverReduceConductance() {
        double bare = RoomModel.faceConductance(0.13, 1, 1, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
        double filmed = RoomModel.faceConductance(0.13, 1, 1, 8, 25);
        assertTrue(filmed < bare);
        assertEquals(1.0 / (1.0 / 8 + 1 / 0.13 + 1.0 / 25), filmed, 1e-12);
    }

    @Test
    void newtonCoolingHasTimeConstantCOverUA() {
        double c = 2.0e6, ua = 400, outside = -10, start = 20;
        double tau = RoomModel.timeConstant(c, ua);
        assertEquals(5000, tau, 1e-9);
        double t = RoomModel.step(start, outside, 0, ua, c, tau);
        // After one τ the deviation from equilibrium is e^-1 of the initial one.
        assertEquals(Math.exp(-1), (t - outside) / (start - outside), 1e-12);
        // Large and small steps agree (closed form, no integration error).
        double many = start;
        for (int i = 0; i < 1000; i++) many = RoomModel.step(many, outside, 0, ua, c, tau / 1000);
        assertEquals(t, many, 1e-9);
        // Never overshoots, even with an absurd step.
        double huge = RoomModel.step(start, outside, 0, ua, c, 1e12);
        assertEquals(outside, huge, 1e-9);
    }

    @Test
    void heatedRoomSettlesAtSourceOverUA() {
        double ua = 250;
        double t = RoomModel.step(0, -15, 5000, ua, 1e6, 1e9);
        assertEquals(-15 + 5000 / ua, t, 1e-6);
    }

    // ------------------------------------------------------------------ flood fill

    /** A 5×5×5 snapshot whose interior 3×3×3 is air, shell of {@code wallG} W/K per face. */
    private static RoomScanner.Snapshot box(double wallG) {
        RoomScanner.Snapshot s = new RoomScanner.Snapshot(0, 0, 0, 7, 7, 7);
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            boolean shell = x >= 1 && x <= 5 && y >= 1 && y <= 5 && z >= 1 && z <= 5
                    && (x == 1 || x == 5 || y == 1 || y == 5 || z == 1 || z == 5);
            boolean inner = x >= 2 && x <= 4 && y >= 2 && y <= 4 && z >= 2 && z <= 4;
            if (shell) s.set(x, y, z, RoomScanner.Kind.WALL, wallG, 0, false);
            else if (inner) s.set(x, y, z, RoomScanner.Kind.PASSABLE, 0, 0, false);
            else s.set(x, y, z, RoomScanner.Kind.PASSABLE, 0, 0, true); // outside: sky
        }
        return s;
    }

    @Test
    void closedBoxIsARoomWithExpectedUA() {
        RoomScanner.Result r = RoomScanner.scan(box(2.0), 3, 3, 3, 100, 180, 0, 0);
        assertTrue(r.enclosed(), r.reason());
        assertEquals(27, r.volume());
        // 3×3 faces per side × 6 sides = 54 wall faces.
        assertEquals(54, r.thermal().wallFaces());
        assertEquals(54 * 2.0, r.thermal().ua(), 1e-6);
        assertTrue(r.contains(2, 2, 2));
        assertFalse(r.contains(1, 1, 1));
    }

    @Test
    void holeToTheSkyIsNotARoom() {
        RoomScanner.Snapshot s = box(2.0);
        s.set(3, 5, 3, RoomScanner.Kind.PASSABLE, 0, 0, true); // roof hole, open to the sky
        RoomScanner.Result r = RoomScanner.scan(s, 3, 3, 3, 100, 180, 0, 0);
        assertFalse(r.enclosed());
    }

    @Test
    void openDoorLeaksButStaysARoom() {
        RoomScanner.Snapshot s = box(2.0);
        s.set(5, 3, 3, RoomScanner.Kind.OPENING, 0.5, 0, false);
        RoomScanner.Result r = RoomScanner.scan(s, 3, 3, 3, 100, 180, 0, 0);
        assertTrue(r.enclosed());
        assertEquals(1, r.thermal().openFaces());
        assertEquals(53 * 2.0 + 180 + 0.5, r.thermal().ua(), 1e-6);
    }

    @Test
    void woolHouseKeepsHeatBetterThanStone() {
        double film = 0;
        double wool = RoomModel.faceConductance(0.04, 1, 1, 8, 25);
        double stone = RoomModel.faceConductance(1.7, 1, 1, 8, 25);
        RoomScanner.Result w = RoomScanner.scan(box(wool), 3, 3, 3, 100, 180, 60000, 0);
        RoomScanner.Result st = RoomScanner.scan(box(stone), 3, 3, 3, 100, 180, 60000, 0);
        assertTrue(w.thermal().equilibrium(-10 + film) < Double.POSITIVE_INFINITY);
        // Same 3 kW furnace: the wool hut ends up far warmer.
        double tw = RoomModel.equilibrium(-10, 3000, w.thermal().ua());
        double ts = RoomModel.equilibrium(-10, 3000, st.thermal().ua());
        assertTrue(tw > ts + 20, "wool " + tw + " vs stone " + ts);
    }
}

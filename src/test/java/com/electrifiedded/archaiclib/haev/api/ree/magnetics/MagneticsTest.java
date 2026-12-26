package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the pure magnetics formulas: inductance scaling, saturation clipping, the frequency
 * dependence of core losses, and the Curie fade of permeability.
 */
class MagneticsTest {

    @Test
    void inductanceScalesWithTurnsSquared() {
        double l1 = Magnetics.inductance(100, 1e-3, 0.1, IronMaterial.MU_R);
        double l2 = Magnetics.inductance(200, 1e-3, 0.1, IronMaterial.MU_R);
        assertEquals(4.0, l2 / l1, 1e-9, "doubling turns quadruples inductance (L ∝ N²)");
    }

    @Test
    void coreRaisesInductanceOverAir() {
        double air = Magnetics.inductance(100, 1e-3, 0.1, 1.0);
        double iron = Magnetics.inductance(100, 1e-3, 0.1, IronMaterial.MU_R);
        assertEquals(IronMaterial.MU_R, iron / air, 1e-6, "the core multiplies L by μr");
    }

    @Test
    void fluxClipsAtSaturation() {
        // A huge H would give an absurd B without the clip.
        double b = Magnetics.fluxDensity(1e9, IronMaterial.MU_R);
        assertEquals(IronMaterial.B_SAT, b, 1e-9, "B saturates at Bs");
    }

    @Test
    void eddyLossGrowsWithFrequency() {
        // A 4×4-voxel solid core (S = 4·4 voxels, l = 16 voxels), full permeability. Loss must rise
        // with frequency; the exact power depends on whether δ fills the cross-section (∝ f²) or is
        // skin-limited (∝ √f), so we assert monotonic growth rather than a fixed exponent.
        double s = 4 * 4 * IronMaterial.VOXEL_SIZE * IronMaterial.VOXEL_SIZE;
        double l = 16 * IronMaterial.VOXEL_SIZE;
        double p1 = Magnetics.eddyLoss(50, 1.0, s, l, IronMaterial.MU_R);
        double p2 = Magnetics.eddyLoss(500, 1.0, s, l, IronMaterial.MU_R);
        assertTrue(p2 > p1, "eddy loss rises with frequency (50Hz=" + p1 + " 500Hz=" + p2 + ")");
    }

    @Test
    void solidCoreHeatsEnoughToMelt() {
        // The calibration fix: a SOLID core (no laminations) dissipates real induction heat. A
        // 16×4×4-voxel bar at B=1 T, 500 Hz should dissipate kilowatts — enough to actually climb
        // toward iron's melting point, unlike the old laminated-sheet formula (t = 0.5 mm) which
        // gave ~hundreds of watts and never melted anything.
        double s = 4 * 4 * IronMaterial.VOXEL_SIZE * IronMaterial.VOXEL_SIZE;
        double l = 16 * IronMaterial.VOXEL_SIZE;
        double v = 16 * 4 * 4 * Math.pow(IronMaterial.VOXEL_SIZE, 3);
        double p = Magnetics.coreLoss(500, 1.0, v, s, l, IronMaterial.MU_R);
        assertTrue(p > 1_000.0, "a solid core at 500 Hz dissipates furnace-scale heat (got " + p + " W)");
    }

    @Test
    void dcHasNoCoreLoss() {
        double s = 4 * 4 * IronMaterial.VOXEL_SIZE * IronMaterial.VOXEL_SIZE;
        double l = 16 * IronMaterial.VOXEL_SIZE;
        double v = 16 * 4 * 4 * Math.pow(IronMaterial.VOXEL_SIZE, 3);
        assertEquals(0.0, Magnetics.coreLoss(0, 1.5, v, s, l, IronMaterial.MU_R), 0.0,
                "DC (f=0) dissipates no core loss");
    }

    @Test
    void poleFieldFallsAsDipoleAwayFromCore() {
        double area = 0.01;
        double radius = Math.sqrt(area / Math.PI);
        double near = Magnetics.poleField(1.0, area, radius);
        double twiceAsFar = Magnetics.poleField(1.0, area, radius * 2.0);
        assertEquals(1.0, near, 1e-9, "the pole face retains its solved core flux");
        assertEquals(1.0 / 8.0, twiceAsFar, 1e-9, "outside a pole B falls as 1/r³");
    }

    @Test
    void poleForceScalesWithFieldSquared() {
        double area = 0.01;
        double f1 = Magnetics.attractionForce(0.25, area);
        double f2 = Magnetics.attractionForce(0.50, area);
        assertEquals(4.0, f2 / f1, 1e-9, "doubling B quadruples pole force");
    }

    @Test
    void permeabilityFadesAboveCurie() {
        assertEquals(IronMaterial.MU_R, Magnetics.permeabilityAt(20), 1e-6, "cold iron has full μr");
        assertEquals(1.0, Magnetics.permeabilityAt(IronMaterial.CURIE_POINT_C + 10), 1e-9,
                "above Curie iron is paramagnetic (μr → 1)");
        // Inside the fade band (0.6·Curie .. Curie) μr drops between full and 1.
        double mid = Magnetics.permeabilityAt(0.8 * IronMaterial.CURIE_POINT_C);
        assertTrue(mid > 1 && mid < IronMaterial.MU_R, "μr fades near Curie (got " + mid + ")");
    }
}

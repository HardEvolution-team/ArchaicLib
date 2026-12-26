package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests the scale convention behind visible electromagnetism: one block is one cubic metre. */
class MagneticItemMassTest {

    @Test
    void ironBlockUsesOneCubicMetreOfIron() {
        assertEquals(IronMaterial.DENSITY, MagneticItemMass.massKg("blockIron", 1), 1e-9,
                "one iron block is 1m³ at 7870 kg/m³");
    }

    @Test
    void ironIngotIsOneNinthOfABlock() {
        assertEquals(IronMaterial.DENSITY / 9.0, MagneticItemMass.massKg("ingotIron", 1), 1e-9,
                "nine ingots form an iron block");
    }

    @Test
    void stackMassScalesLinearly() {
        double one = MagneticItemMass.massKg("ingotIron", 1);
        assertEquals(one * 32, MagneticItemMass.massKg("ingotIron", 32), 1e-6,
                "a stack has the combined physical mass of all its ingots");
    }

    @Test
    void heavierStackNeedsStrongerField() {
        double area = 1.0 / 16.0;
        double ingot = MagneticItemMass.requiredFieldTesla(MagneticItemMass.INGOT_IRON_KG, area, 0.05);
        double block = MagneticItemMass.requiredFieldTesla(MagneticItemMass.BLOCK_IRON_KG, area, 0.05);
        assertTrue(block > ingot * 2.9, "an iron block needs roughly sqrt(9) times the field of an ingot");
    }

    @Test
    void requiredPoleFluxIncludesDistanceFalloff() {
        double area = 0.01;
        double radius = Math.sqrt(area / Math.PI);
        double near = MagneticItemMass.requiredPoleFluxTesla(MagneticItemMass.INGOT_IRON_KG, area, 0.05, radius);
        double twiceAsFar = MagneticItemMass.requiredPoleFluxTesla(MagneticItemMass.INGOT_IRON_KG, area, 0.05, radius * 2.0);
        assertEquals(8.0, twiceAsFar / near, 1e-9,
                "doubling distance needs 2³ more pole flux to overcome the same item weight");
    }

    @Test
    void moreTurnsNeedLessCurrentForSameField() {
        double requiredB = 0.5;
        double fewTurns = MagneticItemMass.requiredCurrentAmps(requiredB, 10, 1.0, IronMaterial.MU_R);
        double manyTurns = MagneticItemMass.requiredCurrentAmps(requiredB, 100, 1.0, IronMaterial.MU_R);
        assertEquals(10.0, fewTurns / manyTurns, 1e-9,
                "the same field needs inversely proportional current as turns increase");
    }
}

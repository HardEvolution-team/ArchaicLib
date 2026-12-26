package com.electrifiedded.archaiclib.haev.api.multiblock;

import com.electrifiedded.archaiclib.haev.api.multiblock.impl.Predicates;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Only the cells that were put exist, relative to the controller; the box size and controller offset follow them. */
class SparsePatternBuilderTest {

    @Test
    void storesOnlyPutCells() {
        SparsePatternBuilder b = new SparsePatternBuilder()
                .where('C', Predicates.any())
                .where('#', Predicates.air())
                .controller('C');
        b.put(0, 0, 0, 'C');
        b.put(-80, -2, 3, '#');
        b.put(80, 5, -70, '#');
        b.put(80, 5, -70, '#'); // same cell twice
        Pattern p = b.build();

        assertEquals(3, p.cellCount());
        assertEquals(161, p.getSizeX());
        assertEquals(8, p.getSizeY());
        assertEquals(74, p.getSizeZ());
        assertEquals(80, p.getControllerOffset().getX());
        assertEquals(2, p.getControllerOffset().getY());
        assertEquals(70, p.getControllerOffset().getZ());
        assertEquals(-80, p.relX(1));
        assertEquals(-2, p.relY(1));
        assertEquals(3, p.relZ(1));
    }

    @Test
    void controllerMustBeTheOrigin() {
        SparsePatternBuilder b = new SparsePatternBuilder().where('C', Predicates.any()).controller('C');
        b.put(1, 0, 0, 'C');
        assertThrows(IllegalStateException.class, b::build);
    }
}

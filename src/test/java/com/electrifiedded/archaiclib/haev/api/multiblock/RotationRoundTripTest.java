package com.electrifiedded.archaiclib.haev.api.multiblock;

import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import com.electrifiedded.archaiclib.haev.tool.StructureCapture;
import net.minecraft.util.EnumFacing;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The validator places pattern cells with {@link Pattern#rotate} and the capture tool
 * normalizes world cells back with {@link StructureCapture#inverseRotate}. If these two are
 * not exact inverses, a structure captured in one orientation fails to validate in another.
 * This pins that invariant for every horizontal facing.
 */
class RotationRoundTripTest {

    @Test
    void rotateThenInverseIsIdentity() {
        int[] rot = new int[2];
        int[] back = new int[2];
        EnumFacing[] horizontals = { EnumFacing.NORTH, EnumFacing.EAST, EnumFacing.SOUTH, EnumFacing.WEST };
        for (EnumFacing facing : horizontals) {
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    Pattern.rotate(x, z, facing, rot);
                    StructureCapture.inverseRotate(rot[0], rot[1], facing, back);
                    assertEquals(x, back[0], "x mismatch for " + facing);
                    assertEquals(z, back[1], "z mismatch for " + facing);
                }
            }
        }
    }

    @Test
    void northIsIdentity() {
        int[] rot = new int[2];
        Pattern.rotate(2, -1, EnumFacing.NORTH, rot);
        assertEquals(2, rot[0]);
        assertEquals(-1, rot[1]);
    }
}

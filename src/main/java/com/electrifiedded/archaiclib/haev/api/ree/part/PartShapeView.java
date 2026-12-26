package com.electrifiedded.archaiclib.haev.api.ree.part;

import net.minecraft.util.EnumFacing;

/** Identity + placement of a part — what picking and rendering need. Server and client both have it. */
public interface PartShapeView {

    int id();

    PartDefinition def();

    int originX();

    int originY();

    int originZ();

    EnumFacing right();

    EnumFacing outward();

    /** Global pixel of local cell {@code local}. */
    default int[] globalCell(int[] local) {
        int[] o = PartGeometry.cellOffset(right(), outward(), local);
        return new int[]{originX() + o[0], originY() + o[1], originZ() + o[2]};
    }
}

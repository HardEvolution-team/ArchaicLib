/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/** One side of a block. */
record PipeFace(BlockPos at, EnumFacing side) {
    BlockPos next() { return at.offset(side); }
    /** the same face as the block beyond sees it */
    PipeFace mirrored() { return new PipeFace(next(), side.getOpposite()); }
}

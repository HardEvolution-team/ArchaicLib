/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.multi;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidStack;
import javax.annotation.Nullable;

/** A tile that joins with others of its class to one body, square across its axis. See {@link MultiBlocks}. */
public interface IMultiTile {
    /** the corner block that holds everything; its own position if it is that one or alone */
    BlockPos multiOrigin();
    int multiWidth();
    int multiLength();
    int multiMaxWidth();
    int multiMaxLength();
    /** if it depends on the width */
    default int multiMaxLength(int width) { return multiMaxLength(); }
    default EnumFacing.Axis multiAxis() { return EnumFacing.Axis.Y; }

    /** belongs to {@code origin} now, whose body has this size */
    void multiJoin(BlockPos origin, int width, int length);
    /** alone again; contents stay */
    void multiLeave();
    /** the body is complete, called for each block of it */
    void multiDone();

    /** takes over a setting from another part, such as the windows */
    default void multiCopy(IMultiTile from) {}

    // ---- contents, in the origin ----

    /** for so many blocks */
    default void multiRoom(int blocks) {}
    @Nullable default FluidStack multiFluid() { return null; }
    /** what one block holds */
    default int multiPerBlock() { return 0; }
    default void multiFill(FluidStack f) {}
    default void multiClear() {}
}

/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.util.math.BlockPos;

/** The tile that moves a {@link EntityDriven}. */
public interface IContraptionDriver {
    BlockPos driverPos();
    boolean drives(EntityContraption e);
    /** found it again after loading */
    void attachContraption(EntityDriven e);
    /** a part stopped it, or lets it go on */
    void contraptionStalled();
    boolean driverValid();
}

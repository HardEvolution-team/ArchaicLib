/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.util.EnumFacing;

/** A tile whose shaft ends turn differently (gearbox, clutch, gearshift...): speed factor of an end against the tile. */
public interface ISplitShaft {
    float shaftFactor(EnumFacing side);
}

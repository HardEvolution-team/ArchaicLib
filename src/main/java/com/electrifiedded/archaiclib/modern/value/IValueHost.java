/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.value;

import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;

/** A tile with a field, or another one on each side. See {@link ValueBoxes}. */
public interface IValueHost {
    /** the field that belongs to this side; null = none */
    @Nullable IValueBox valueOn(EnumFacing side);
    IValueBox[] NO_VALUES = {};
    /** several fields on one side; their order must be the same on server and client */
    default IValueBox[] valuesOn(EnumFacing side) { IValueBox v = valueOn(side); return v == null ? NO_VALUES : new IValueBox[]{v}; }
}

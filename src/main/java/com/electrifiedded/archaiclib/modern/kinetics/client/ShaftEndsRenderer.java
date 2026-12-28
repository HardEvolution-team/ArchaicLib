/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics.client;

import com.electrifiedded.archaiclib.modern.kinetics.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;

/** Draws a separate shaft end on each side that has one; the ends of an {@link ISplitShaft} turn on their own. */
public class ShaftEndsRenderer<T extends TileKinetic> extends KineticRenderer<T> {
    private final PartialModel end;

    /** @param end half shaft made for south */
    public ShaftEndsRenderer(PartialModel end) { this.end = end; }

    @Override protected boolean batched() { return getClass() == ShaftEndsRenderer.class; }

    @Override
    protected void parts(T t, IBlockState s, float partial) {
        IRotor r = (IRotor) s.getBlock();
        for (EnumFacing f : EnumFacing.VALUES) {
            if (!r.shaftTowards(t.getWorld(), t.getPos(), s, f)) continue;
            float factor = t instanceof ISplitShaft && t.hasSource() ? ((ISplitShaft) t).shaftFactor(f) : 1;
            turn(end.model(), s, f.getAxis(), angle(t, s, f.getAxis(), factor, partial), f, false);
        }
    }
}

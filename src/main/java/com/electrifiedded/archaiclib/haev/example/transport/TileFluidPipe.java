package com.electrifiedded.archaiclib.haev.example.transport;

import com.electrifiedded.archaiclib.haev.api.transport.AbstractTransportManager;
import com.electrifiedded.archaiclib.haev.api.transport.FluidTransportManager;
import com.electrifiedded.archaiclib.haev.api.transport.TilePipeBase;

/** Fluid pipe tile: joins the {@link FluidTransportManager} grid. Carries no tank of its own. */
public class TileFluidPipe extends TilePipeBase {

    @Override
    protected AbstractTransportManager<?> manager() {
        return FluidTransportManager.INSTANCE;
    }
}

package com.electrifiedded.archaiclib.haev.example.transport;

import com.electrifiedded.archaiclib.haev.api.transport.AbstractTransportManager;
import com.electrifiedded.archaiclib.haev.api.transport.ItemTransportManager;
import com.electrifiedded.archaiclib.haev.api.transport.TilePipeBase;

/** Item pipe tile: joins the {@link ItemTransportManager} grid. Carries no inventory of its own. */
public class TileItemPipe extends TilePipeBase {

    @Override
    protected AbstractTransportManager<?> manager() {
        return ItemTransportManager.INSTANCE;
    }
}

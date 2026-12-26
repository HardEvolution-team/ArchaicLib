package com.electrifiedded.archaiclib.haev.api.transport;

import net.minecraft.tileentity.TileEntity;

/**
 * Base tile for a transport pipe. Deliberately <b>not</b> {@link net.minecraft.util.ITickable}: a
 * pipe computes nothing on its own (checklist #1). It only holds a reference to its manager and
 * (un)registers with it across the load lifecycle, server-side, exactly once — the manager owns all
 * ticking and transfer for the whole grid (checklist #3).
 *
 * <p>State-free pipes could skip the TE entirely (checklist #2); we keep a light TE so the
 * registration lifecycle has a hook and so future per-pipe state (filters, upgrades) has a home.
 */
public abstract class TilePipeBase extends TileEntity implements IPipeConnectable {

    private boolean registered;

    /** The manager this pipe joins (item or fluid). */
    protected abstract AbstractTransportManager<?> manager();

    @Override
    public void onLoad() {
        super.onLoad();
        join();
    }

    @Override
    public void invalidate() {
        super.invalidate();
        leave();
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        leave();
    }

    private void join() {
        if (world != null && !world.isRemote && !registered) {
            manager().register(this);
            registered = true;
        }
    }

    private void leave() {
        if (world != null && !world.isRemote && registered) {
            manager().unregister(this);
            registered = false;
        }
    }
}

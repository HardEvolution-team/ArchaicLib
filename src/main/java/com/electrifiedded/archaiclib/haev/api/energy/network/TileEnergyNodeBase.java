package com.electrifiedded.archaiclib.haev.api.energy.network;

import net.minecraft.tileentity.TileEntity;

/**
 * Base tile for anything that joins a HellYeah {@link EnergyNetwork} — storage devices and pure
 * conduits alike. Handles only the registration lifecycle: it (un)registers with
 * {@link EnergyNetworkManager} on load / invalidate / chunk-unload, server-side, exactly once.
 *
 * <p>Subclasses supply the {@link IEnergyConnectable} behaviour (role, connectivity, storage).
 * {@link TileEnergyStorageBase} builds on this for storage-backed nodes; a cable can extend it
 * directly with a {@code CONDUIT} role and a {@code null} storage.
 */
public abstract class TileEnergyNodeBase extends TileEntity implements IEnergyConnectable {

    private boolean registered;

    @Override
    public void onLoad() {
        super.onLoad();
        joinNetwork();
    }

    @Override
    public void invalidate() {
        super.invalidate();
        leaveNetwork();
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        leaveNetwork();
    }

    private void joinNetwork() {
        if (world != null && !world.isRemote && !registered) {
            EnergyNetworkManager.INSTANCE.register(this, this);
            registered = true;
        }
    }

    private void leaveNetwork() {
        if (world != null && !world.isRemote && registered) {
            EnergyNetworkManager.INSTANCE.unregister(this);
            registered = false;
        }
    }
}

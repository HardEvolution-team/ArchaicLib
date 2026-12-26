package com.electrifiedded.archaiclib.haev.api.ree.network;

import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import net.minecraft.world.World;

import java.util.Collection;

/**
 * A source of circuit devices that are NOT tile entities — e.g. pixel parts, which live as world
 * data. Registered once with {@link ReeNetworkManager#addDeviceProvider}; on every grid rebuild the
 * manager asks each provider for the devices in that world and joins them into the grids their
 * terminals touch. This keeps {@code api.ree.network} free of any content package.
 */
public interface IReeDeviceProvider {

    /** Every device this provider currently has in {@code world} (server side). */
    Collection<? extends IReeDevice> devices(World world);
}

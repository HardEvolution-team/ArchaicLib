package com.electrifiedded.archaiclib.haev.api.transport;

import net.minecraft.util.EnumFacing;

/**
 * Implemented by a pipe tile so its {@link AbstractTransportManager} can walk connectivity. A pipe
 * carries no payload of its own — it only links neighbours into one transport network. Which
 * manager a pipe belongs to (item vs fluid) is decided by which manager it registers with, not by
 * this interface.
 */
public interface IPipeConnectable {

    /**
     * Whether this pipe connects on the given side — i.e. payload may flow through that face, to a
     * neighbouring pipe (extending the network) or to a machine's capability (an endpoint). Simple
     * pipes connect on all six faces.
     */
    default boolean connects(EnumFacing side) {
        return true;
    }
}

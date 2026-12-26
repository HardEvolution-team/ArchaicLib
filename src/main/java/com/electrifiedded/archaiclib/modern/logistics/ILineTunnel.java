/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.util.EnumFacing;

/** A tile right above an {@link ItemLine} that the items pass through (tunnel). */
public interface ILineTunnel {
    /**
     * An item is about to come in; the tunnel may take some of {@code c.stack} away. Both sides, only the server may change something.
     * @return false: it has to wait
     */
    boolean entersTunnel(Carried c, EnumFacing moving);
    /** Server side: something passes this side of the tunnel. */
    void passedTunnel(EnumFacing side, boolean inward);
    /** Server side: so many items came in. */
    default void countedTunnel(int items) {}
}

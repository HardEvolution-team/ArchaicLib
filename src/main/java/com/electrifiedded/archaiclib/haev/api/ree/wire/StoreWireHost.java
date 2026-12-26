package com.electrifiedded.archaiclib.haev.api.ree.wire;

import net.minecraft.util.math.BlockPos;

import java.util.Set;

/**
 * An {@link IWireHost} view of one block position's free wire in a {@link WireStore} — the bridge
 * that lets the circuit assembler treat data-stored wire exactly like the old tile-hosted wire. It
 * holds no state of its own; {@link #wireVoxels()} reads straight from the store, so it always
 * reflects the current contents at that position.
 */
public final class StoreWireHost implements IWireHost {

    private final BlockPos pos;
    private final WireStore store;

    public StoreWireHost(BlockPos pos, WireStore store) {
        this.pos = pos;
        this.store = store;
    }

    @Override public BlockPos wirePos() { return pos; }

    @Override public Set<WireVoxel> wireVoxels() { return store.at(pos.toLong()); }
}

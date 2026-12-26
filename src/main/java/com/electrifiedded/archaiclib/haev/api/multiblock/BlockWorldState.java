package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.capabilities.Capability;

import javax.annotation.Nullable;

/**
 * Read-only view of a single captured cell, handed to {@link IPredicate#test}.
 *
 * <p>All data here was captured on the main thread into an immutable snapshot, so a
 * {@code BlockWorldState} is safe to read from a worker thread. Capability presence and
 * OreDictionary ids were probed at capture time (only for the capabilities/ores the
 * pattern's predicates actually care about) — that is why predicates never touch the
 * live world.
 *
 * <p>This object is a <b>cursor</b>: the validator re-points a single instance at each
 * cell in turn to avoid per-block allocation (see requirement §3). It is confined to one
 * validation job on one thread, never shared, so mutation is safe and lock-free.
 */
public final class BlockWorldState {

    // Backing snapshot arrays (owned by the validator; not modified here).
    private IBlockState state;
    private BlockPos worldPos;
    private BlockPos relativePos;
    private CapabilityProbe capabilities;
    private int[] oreIds;

    /** Re-point this cursor at another cell. Package-private: only the validator calls it. */
    public void set(IBlockState state, BlockPos worldPos, BlockPos relativePos,
                    CapabilityProbe capabilities, int[] oreIds) {
        this.state = state;
        this.worldPos = worldPos;
        this.relativePos = relativePos;
        this.capabilities = capabilities;
        this.oreIds = oreIds;
    }

    public IBlockState getBlockState() {
        return state;
    }

    public Block getBlock() {
        return state.getBlock();
    }

    /** Absolute world position of this cell. */
    public BlockPos getPos() {
        return worldPos;
    }

    /** Position relative to the controller (0,0,0 = controller), in canonical orientation. */
    public BlockPos getRelativePos() {
        return relativePos;
    }

    /** True if the cell's tile-entity exposed {@code cap} at capture time (any side). */
    public boolean hasCapability(Capability<?> cap) {
        return capabilities != null && capabilities.has(cap);
    }

    /** True if the block was registered under {@code oreId} (OreDictionary id) at capture time. */
    public boolean hasOre(int oreId) {
        if (oreIds == null) return false;
        for (int id : oreIds) {
            if (id == oreId) return true;
        }
        return false;
    }

    /** Precomputed capability presence for a cell — a tiny immutable bitset-like holder. */
    public interface CapabilityProbe {
        boolean has(Capability<?> cap);
    }
}

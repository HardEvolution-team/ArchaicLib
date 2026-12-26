package com.electrifiedded.archaiclib.haev.api.multiblock.event;

import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockControllerBase;
import net.minecraft.util.math.BlockPos;

/** Fired when a part is registered into a formed structure. */
public class MultiblockPartAddedEvent extends MultiblockEvent {

    private final BlockPos partPos;

    public MultiblockPartAddedEvent(MultiblockControllerBase controller, BlockPos partPos) {
        super(controller);
        this.partPos = partPos;
    }

    public BlockPos getPartPos() {
        return partPos;
    }
}

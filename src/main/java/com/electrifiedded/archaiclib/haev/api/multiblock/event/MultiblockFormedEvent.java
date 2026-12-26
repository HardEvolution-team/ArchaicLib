package com.electrifiedded.archaiclib.haev.api.multiblock.event;

import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockControllerBase;

/** Fired after a structure successfully forms. */
public class MultiblockFormedEvent extends MultiblockEvent {
    public MultiblockFormedEvent(MultiblockControllerBase controller) {
        super(controller);
    }
}

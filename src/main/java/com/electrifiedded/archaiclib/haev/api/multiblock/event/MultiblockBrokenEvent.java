package com.electrifiedded.archaiclib.haev.api.multiblock.event;

import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockControllerBase;

/** Fired after a previously-formed structure breaks. */
public class MultiblockBrokenEvent extends MultiblockEvent {
    public MultiblockBrokenEvent(MultiblockControllerBase controller) {
        super(controller);
    }
}

package com.electrifiedded.archaiclib.haev.api.multiblock.event;

import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockControllerBase;
import net.minecraftforge.fml.common.eventhandler.Event;

/**
 * Base class for multiblock lifecycle events, fired on {@link net.minecraftforge.common.MinecraftForge#EVENT_BUS}
 * on the server thread. GroovyScript recipes and other mods can subscribe to react to
 * structures forming/breaking (requirement §1.1).
 */
public abstract class MultiblockEvent extends Event {

    private final MultiblockControllerBase controller;

    protected MultiblockEvent(MultiblockControllerBase controller) {
        this.controller = controller;
    }

    public MultiblockControllerBase getController() {
        return controller;
    }
}

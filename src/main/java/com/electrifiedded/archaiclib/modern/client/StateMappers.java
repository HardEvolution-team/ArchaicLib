/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.block.statemap.IStateMapper;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.*;

import java.util.*;

/**
 * State mappers that can be given in preInit. Forge keeps them by the name of the block, and before the blocks are
 * registered they have none: all given then would count as one, only the last would stay.
 */
public final class StateMappers {
    private StateMappers() {}
    private static final Map<Block, IStateMapper> ALL = new IdentityHashMap<>();
    public static void set(Block b, IStateMapper m) {
        if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(StateMappers.class);
        ALL.put(b, m);
    }
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void register(ModelRegistryEvent e) { ALL.forEach(ModelLoader::setCustomStateMapper); }
}

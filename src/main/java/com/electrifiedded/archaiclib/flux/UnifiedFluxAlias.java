package com.electrifiedded.archaiclib.flux;

import com.electrifiedded.archaiclib.Reference;
import com.google.common.eventbus.EventBus;
import net.minecraftforge.fml.common.DummyModContainer;
import net.minecraftforge.fml.common.LoadController;
import net.minecraftforge.fml.common.ModMetadata;

/**
 * Keeps the mod id {@code unifiedflux} present while the module unifies IC2. Other mods ask for it to switch off EU
 * bridges of their own (IC2 WTH does), and two bridges at once would count energy twice.
 */
public final class UnifiedFluxAlias extends DummyModContainer {
    public UnifiedFluxAlias() {
        super(new ModMetadata());
        ModMetadata meta = getMetadata();
        meta.modId = "unifiedflux";
        meta.name = "Unified Flux";
        meta.version = Reference.VERSION;
        meta.description = "One energy for every mod. Part of ArchaicLib.";
        meta.parent = Reference.MOD_ID;
        meta.authorList.add("electrifiedded");
    }

    @Override public boolean registerBus(EventBus bus, LoadController controller) { return true; }
}

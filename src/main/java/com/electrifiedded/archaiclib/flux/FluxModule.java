package com.electrifiedded.archaiclib.flux;

import com.electrifiedded.archaiclib.flux.api.FluxCapabilities;
import com.electrifiedded.archaiclib.flux.compat.galacticraft.GCItemPort;
import com.electrifiedded.archaiclib.flux.compat.gregtech.GTItemPort;
import com.electrifiedded.archaiclib.flux.compat.hbm.HBMItemPort;
import com.electrifiedded.archaiclib.flux.compat.ic2.IC2Compat;
import com.electrifiedded.archaiclib.flux.core.FluxConfig;
import com.electrifiedded.archaiclib.flux.core.FluxSwitches;
import com.electrifiedded.archaiclib.flux.core.ItemPorts;
import com.electrifiedded.archaiclib.flux.core.Ports;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;
import org.apache.logging.log4j.LogManager;

/** Unified Flux, once a mod of its own: one energy for every mod, 1:1. Everything public lies in {@code flux.api}. */
public final class FluxModule {
    private FluxModule() {}

    public static void preInit() {
        // Blocks of other mods may offer the capability even while the module is off.
        FluxCapabilities.register();
        if (!FluxSwitches.ACTIVE) return;
        Ports.register();
        MinecraftForge.EVENT_BUS.register(ItemPorts.class);
        // IC2 first: Galacticraft's items follow its item API when it is installed.
        if (unified("ic2", "ic2/")) IC2Compat.init();
        if (unified("gregtech", "gregtech/")) GTItemPort.init();
        if (unified("hbm", "com/hbm/")) HBMItemPort.init();
        if (unified("galacticraftcore", "micdoodle8/")) GCItemPort.init();
        LogManager.getLogger("Unified Flux").info("Energy mode: {}", FluxConfig.mode);
    }

    /** Installed and not switched off. */
    public static boolean unified(String modid, String classes) { return FluxSwitches.covers(classes) && Loader.isModLoaded(modid); }
}

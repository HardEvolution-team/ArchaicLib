package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.config.Modules;
import org.apache.logging.log4j.LogManager;

/** What of Unified Flux is on, fixed when the game starts. Asked by the loading plugin, so no Minecraft classes here. */
public final class FluxSwitches {
    private FluxSwitches() {}

    /** The standalone mod does the same work. Both at once would patch every class twice. */
    private static final boolean STANDALONE =
            FluxSwitches.class.getClassLoader().getResource("electrifiedded/unifiedflux/UnifiedFluxLoadingPlugin.class") != null;

    public static final boolean ACTIVE = Modules.AtStart.UNIFIED_FLUX && !STANDALONE;

    private static final boolean IC2 = FluxConfig.ic2, GREGTECH = FluxConfig.gregtech, MEKANISM = FluxConfig.mekanism,
            GALACTICRAFT = FluxConfig.galacticraft, BUILDCRAFT = FluxConfig.buildcraft, HBM = FluxConfig.hbm;

    static {
        if (STANDALONE && Modules.AtStart.UNIFIED_FLUX)
            LogManager.getLogger("Unified Flux").warn("The standalone Unified Flux mod is installed: the module of ArchaicLib stays off. Remove the mod to use the module.");
    }

    /** Whether the mod this class belongs to is to be unified. {@code name} is an internal class name, with slashes. */
    public static boolean covers(String name) {
        if (name.startsWith("ic2/") || name.startsWith("com/ded/icwth/")) return IC2;
        if (name.startsWith("gregtech/")) return GREGTECH;
        if (name.startsWith("mekanism/")) return MEKANISM;
        if (name.startsWith("micdoodle8/")) return GALACTICRAFT;
        if (name.startsWith("buildcraft/")) return BUILDCRAFT;
        if (name.startsWith("com/hbm/")) return HBM;
        return true;
    }
}

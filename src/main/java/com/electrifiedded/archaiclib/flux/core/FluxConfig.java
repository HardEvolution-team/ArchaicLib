package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.api.FluxMode;
import net.minecraftforge.common.config.Config;

/** {@code config/archaiclib/flux.cfg}. The module itself is switched in {@code Modules}. */
@Config(modid = "archaiclib", name = "archaiclib/flux")
@Config.LangKey("archaiclib.flux")
public final class FluxConfig {
    private FluxConfig() {}

    @Config.Comment({
            "Rules for moving energy between machines. Amounts are 1:1 in every mode.",
            "FE: no voltage. IC2 and GregTech machines do not explode and cables do not melt.",
            "EU: IC2 rules. Packets are limited by the source tier; too high a tier explodes the receiver.",
            "GTEU: GregTech rules. As EU, but only whole amps move and the receiver limits them too."})
    @Config.LangKey("archaiclib.flux.mode")
    @Config.RequiresMcRestart
    public static FluxMode mode = FluxMode.FE;

    @Config.Comment("Show RF, FE, EU, J and MJ amounts as HYEU")
    @Config.LangKey("archaiclib.flux.hyeuText")
    public static boolean hyeuText = true;

    @Config.Comment("Unify IndustrialCraft 2 and its addons. Off: the mod keeps its own energy, the same for the mods below")
    @Config.LangKey("archaiclib.flux.ic2")
    @Config.RequiresMcRestart
    public static boolean ic2 = true;

    @Config.Comment("Unify GregTech CE")
    @Config.LangKey("archaiclib.flux.gregtech")
    @Config.RequiresMcRestart
    public static boolean gregtech = true;

    @Config.Comment("Unify Mekanism")
    @Config.LangKey("archaiclib.flux.mekanism")
    @Config.RequiresMcRestart
    public static boolean mekanism = true;

    @Config.Comment("Unify Galacticraft")
    @Config.LangKey("archaiclib.flux.galacticraft")
    @Config.RequiresMcRestart
    public static boolean galacticraft = true;

    @Config.Comment("Unify BuildCraft")
    @Config.LangKey("archaiclib.flux.buildcraft")
    @Config.RequiresMcRestart
    public static boolean buildcraft = true;

    @Config.Comment("Unify HBM's Nuclear Tech")
    @Config.LangKey("archaiclib.flux.hbm")
    @Config.RequiresMcRestart
    public static boolean hbm = true;
}

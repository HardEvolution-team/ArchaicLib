package com.electrifiedded.archaiclib.config;

import net.minecraftforge.common.config.Config;

/**
 * On/off switches of everything in the library that works by itself: {@code config/archaiclib/modules.cfg}. Settings of a
 * module lie in a file of their own next to it. APIs that ports call have no switch: they do nothing until a port uses them.
 *
 * <p>{@link EarlyConfig} fills the fields before any mod class is loaded, so coremod patches and mixins can ask too.
 * Switches marked as needing a restart are read through {@link AtStart}, so an edit in the menu cannot switch half of a
 * module while the game runs.</p>
 */
@Config(modid = "archaiclib", name = "archaiclib/modules")
@Config.LangKey("archaiclib.modules")
public final class Modules {
    private Modules() {}

    // applied at once

    @Config.LangKey("archaiclib.modules.grass")
    @Config.Comment("Grass, cattails and vines drawn over the terrain. Settings: hyg.cfg")
    public static boolean grass = true;

    @Config.LangKey("archaiclib.modules.horrorShader")
    @Config.Comment("The Horror shader. Settings: world_shaders.cfg")
    public static boolean horrorShader = false;

    @Config.LangKey("archaiclib.modules.gothicTextures")
    @Config.Comment("The Gothic texture pack. Settings: texture_packs.cfg")
    public static boolean gothicTextures = false;

    @Config.LangKey("archaiclib.modules.climate")
    @Config.Comment("Climate, body temperature and temperature of items. Settings: climate.cfg")
    public static boolean climate = false;

    // applied after a restart

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.unifiedFlux")
    @Config.Comment("Unified Flux: EU, FE, RF, J, MJ and gJ are one energy, 1:1, without converters. Settings: flux.cfg")
    public static boolean unifiedFlux = false;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.explosions")
    @Config.Comment("Explosion engine with shock waves and its effects. Off: mods that use it get ordinary explosions")
    public static boolean explosions = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.realisticEnergy")
    @Config.Comment({"Realistic Energy Engine: wires, coils, circuits, their blocks and items.",
            "Switching off a module that has blocks removes these blocks from existing worlds"})
    public static boolean realisticEnergy = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.energyDevices")
    @Config.Comment("HellYeah energy blocks: generator, consumer, cell, cable, battery")
    public static boolean energyDevices = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.pipes")
    @Config.Comment("Item pipe and fluid pipe")
    public static boolean pipes = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.hatches")
    @Config.Comment("Multiblock hatches. Multiblocks of other mods may need them")
    public static boolean hatches = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.testMachines")
    @Config.Comment("Test assembler and the GUI debug block")
    public static boolean testMachines = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.structureTools")
    @Config.Comment("Structure wand, multiblock builder and /structuretool")
    public static boolean structureTools = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.legacyPacks")
    @Config.Comment("Translation of 1.8 resource packs, so their models look right")
    public static boolean legacyPacks = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.jeiPages")
    @Config.Comment("Pages of the library and of ports in JEI/HEI")
    public static boolean jeiPages = true;

    @Config.RequiresMcRestart
    @Config.LangKey("archaiclib.modules.originalDownloads")
    @Config.Comment("Download of original mod files that ports need. Off: put them into archaic_originals yourself. Settings: originals.cfg")
    public static boolean originalDownloads = true;

    /** The switches as they were when the game started. */
    public static final class AtStart {
        private AtStart() {}

        public static final boolean UNIFIED_FLUX = unifiedFlux, EXPLOSIONS = explosions, REALISTIC_ENERGY = realisticEnergy,
                ENERGY_DEVICES = energyDevices, PIPES = pipes, HATCHES = hatches, TEST_MACHINES = testMachines,
                STRUCTURE_TOOLS = structureTools, LEGACY_PACKS = legacyPacks, JEI_PAGES = jeiPages,
                ORIGINAL_DOWNLOADS = originalDownloads;

        /** Remembers the current values. */
        static void remember() {}
    }
}

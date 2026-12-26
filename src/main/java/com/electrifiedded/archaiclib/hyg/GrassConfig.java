package com.electrifiedded.archaiclib.hyg;

import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Config(modid = Tags.MOD_ID, name = Tags.MOD_ID + "/hyg")
@Config.LangKey("hyg.config.title")
public class GrassConfig {

    @Config.Comment("Grass rendering configuration")
    public static GrassSettings grass = new GrassSettings();

    public static class GrassSettings {
        @Config.Comment("Render style: 0 = realistic, 1 = pixel (Minecraft-style tufts)")
        @Config.RangeInt(min = 0, max = 1)
        @Config.LangKey("hyg.config.grass.renderStyle")
        public int renderStyle = 0;

        @Config.Comment("Number of grass blades per block right around the camera (realistic style); falls with distance, constant on screen")
        @Config.RangeInt(min = 1, max = 600)
        @Config.LangKey("hyg.config.grass.bladesPerBlock")
        public int bladesPerBlock = 320;

        @Config.Comment("Number of pixel grass tufts per block (pixel style)")
        @Config.RangeInt(min = 1, max = 24)
        @Config.LangKey("hyg.config.grass.pixelTuftsPerBlock")
        public int pixelTuftsPerBlock = 6;

        @Config.Comment("Base height of the grass")
        @Config.RangeDouble(min = 0.1, max = 5.0)
        @Config.LangKey("hyg.config.grass.baseHeight")
        public float baseHeight = 0.26f;

        @Config.Comment("Height variation based on noise")
        @Config.RangeDouble(min = 0.0, max = 5.0)
        @Config.LangKey("hyg.config.grass.heightVariation")
        public float heightVariation = 0.42f;

        @Config.Comment("Scale of the smooth height noise")
        @Config.RangeDouble(min = 1.0, max = 200.0)
        @Config.LangKey("hyg.config.grass.noiseScale")
        public float noiseScale = 15.0f;

        @Config.Comment("Half width of a single grass blade in blocks (realistic style)")
        @Config.RangeDouble(min = 0.002, max = 0.2)
        @Config.LangKey("hyg.config.grass.bladeWidth")
        public float bladeWidth = 0.0078f;

        @Config.Comment("Maximum distance (in blocks) to render vegetation")
        @Config.RangeDouble(min = 16.0, max = 256.0)
        @Config.LangKey("hyg.config.grass.renderDistance")
        public float renderDistance = 80.0f;

        @Config.Comment("Level of detail bias: higher keeps full density further away (costs performance)")
        @Config.RangeDouble(min = 0.25, max = 4.0)
        @Config.LangKey("hyg.config.grass.lodBias")
        public float lodBias = 1.0f;

        @Config.Comment("Enable frustum culling")
        @Config.LangKey("hyg.config.grass.enableFrustumCulling")
        public boolean enableFrustumCulling = true;

        @Config.Comment("List of block registry names that can have grass on them")
        @Config.LangKey("hyg.config.grass.grassBlocks")
        public String[] grassBlocks = new String[]{"minecraft:grass"};

        @Config.Comment("Enable ambient occlusion at the base of the grass")
        @Config.LangKey("hyg.config.grass.enableAO")
        public boolean enableAO = true;

        @Config.Comment("How much blades lean and curve (realistic style)")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        @Config.LangKey("hyg.config.grass.bladeCurvature")
        public float bladeCurvature = 0.7f;

        @Config.Comment("Specular highlight strength (realistic style)")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        @Config.LangKey("hyg.config.grass.specularStrength")
        public float specularStrength = 0.22f;

        @Config.Comment("Light shining through backlit blades (sunsets!)")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        @Config.LangKey("hyg.config.grass.translucency")
        public float translucency = 0.7f;

        @Config.Comment("Colour variation: dry patches, yellow tips, per-blade hue shifts")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        @Config.LangKey("hyg.config.grass.colorVariation")
        public float colorVariation = 0.75f;

        @Config.Comment("Grass brightness multiplier (1.0 = neutral, lower = darker)")
        @Config.RangeDouble(min = 0.3, max = 2.0)
        @Config.LangKey("hyg.config.grass.brightness")
        public float brightness = 1.0f;

        @Config.Comment("Vegetation bends away from the player in real time")
        @Config.LangKey("hyg.config.grass.playerInteraction")
        public boolean playerInteraction = true;

        @Config.Comment("Soil and thatch under the blades instead of the block's pixel texture (realistic style)")
        @Config.LangKey("hyg.config.grass.groundCover")
        public boolean groundCover = true;

        @Config.Comment("Internal: version of the default look, do not edit")
        @Config.LangKey("hyg.config.grass.lookVersion")
        public int lookVersion = 0;
    }

    private static final int LOOK_VERSION = 2;
    private static boolean migrated = false;

    /** Values of an older config that were never touched by the player follow the new defaults. */
    static void migrate() {
        if (migrated) return;
        migrated = true;
        if (grass.lookVersion >= LOOK_VERSION) return;
        GrassSettings d = new GrassSettings();
        if (grass.bladesPerBlock == 48) grass.bladesPerBlock = d.bladesPerBlock;
        if (same(grass.baseHeight, 0.5f)) grass.baseHeight = d.baseHeight;
        if (same(grass.heightVariation, 0.9f)) grass.heightVariation = d.heightVariation;
        if (same(grass.bladeWidth, 0.045f)) grass.bladeWidth = d.bladeWidth;
        if (same(grass.specularStrength, 0.08f)) grass.specularStrength = d.specularStrength;
        if (same(grass.translucency, 0.6f)) grass.translucency = d.translucency;
        if (same(grass.colorVariation, 0.6f)) grass.colorVariation = d.colorVariation;
        if (same(grass.brightness, 0.94f)) grass.brightness = d.brightness;
        grass.lookVersion = LOOK_VERSION;
        ConfigManager.sync(Tags.MOD_ID, Config.Type.INSTANCE);
    }

    private static boolean same(float a, float b) {
        return Math.abs(a - b) < 1e-4f;
    }

    @Config.Comment("Wind configuration (shared by all vegetation)")
    public static WindSettings wind = new WindSettings();

    public static class WindSettings {
        @Config.Comment("Overall wind strength")
        @Config.RangeDouble(min = 0.0, max = 3.0)
        @Config.LangKey("hyg.config.wind.strength")
        public float strength = 1.0f;

        @Config.Comment("How fast gusts travel across the landscape")
        @Config.RangeDouble(min = 0.0, max = 4.0)
        @Config.LangKey("hyg.config.wind.gustSpeed")
        public float gustSpeed = 1.0f;

        @Config.Comment("Wind gets stronger during rain and thunderstorms")
        @Config.LangKey("hyg.config.wind.weatherAffectsWind")
        public boolean weatherAffectsWind = true;
    }

    @Config.Comment("Performance configuration")
    public static PerformanceSettings performance = new PerformanceSettings();

    public static class PerformanceSettings {
        @Config.Comment("Maximum chunks (re)built per frame per vegetation type. Lower = smoother, slower pop-in")
        @Config.RangeInt(min = 1, max = 64)
        @Config.LangKey("hyg.config.performance.chunkBuildsPerFrame")
        public int chunkBuildsPerFrame = 6;

        @Config.Comment("Skip grass hidden behind terrain and buildings (GPU occlusion queries)")
        @Config.LangKey("hyg.config.performance.occlusionCulling")
        public boolean occlusionCulling = true;

        @Config.Comment("Only entities within this distance of the player trample grass")
        @Config.RangeDouble(min = 8.0, max = 256.0)
        @Config.LangKey("hyg.config.performance.trampleEntityRange")
        public float trampleEntityRange = 64.0f;
    }

    @Config.Comment("Cattail rendering configuration (swamps and river shallows)")
    public static CattailSettings cattail = new CattailSettings();

    public static class CattailSettings {
        @Config.Comment("Enable procedurally generated cattails in swamps and river shallows")
        @Config.LangKey("hyg.config.cattail.enableCattails")
        public boolean enableCattails = true;

        @Config.Comment("Number of cattails per block on swamp edges")
        @Config.RangeInt(min = 1, max = 50)
        @Config.LangKey("hyg.config.cattail.cattailsPerBlock")
        public int cattailsPerBlock = 3;

        @Config.Comment("Fraction of eligible shallow-water blocks that grow cattails (0..1)")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        @Config.LangKey("hyg.config.cattail.cattailDensity")
        public float cattailDensity = 0.12f;

        @Config.Comment("Base height of the cattail stem above the water")
        @Config.RangeDouble(min = 0.5, max = 3.0)
        @Config.LangKey("hyg.config.cattail.baseHeight")
        public float baseHeight = 1.3f;

        @Config.Comment("Size of the brown cattail head")
        @Config.RangeDouble(min = 0.1, max = 1.0)
        @Config.LangKey("hyg.config.cattail.headSize")
        public float headSize = 0.4f;

        @Config.Comment("Wind sway strength")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        @Config.LangKey("hyg.config.cattail.swayStrength")
        public float swayStrength = 0.3f;
    }

    @Config.Comment("Entity trampling configuration")
    public static TrampleSettings trample = new TrampleSettings();

    public static class TrampleSettings {
        @Config.Comment("Enable grass trampling by entities")
        @Config.LangKey("hyg.config.trample.enableTrampling")
        public boolean enableTrampling = true;

        @Config.Comment("Time (in seconds) for grass to fully recover")
        @Config.RangeInt(min = 1, max = 3600)
        @Config.LangKey("hyg.config.trample.recoveryTimeSeconds")
        public int recoveryTimeSeconds = 300;

        @Config.Comment("Radius of the trample effect per entity")
        @Config.RangeDouble(min = 0.1, max = 2.0)
        @Config.LangKey("hyg.config.trample.trampleRadius")
        public float trampleRadius = 0.6f;
    }

    @Config.Comment("Jungle vine rendering configuration")
    public static VineSettings vine = new VineSettings();

    public static class VineSettings {
        @Config.Comment("Enable procedurally generated hanging vines in jungles")
        @Config.LangKey("hyg.config.vine.enableVines")
        public boolean enableVines = true;

        @Config.Comment("Maximum vines hanging from a single leaf block")
        @Config.RangeInt(min = 1, max = 20)
        @Config.LangKey("hyg.config.vine.vinesPerBlock")
        public int vinesPerBlock = 2;

        @Config.Comment("Minimum length (in blocks) of a vine")
        @Config.RangeDouble(min = 1.0, max = 10.0)
        @Config.LangKey("hyg.config.vine.minLength")
        public float minLength = 2.0f;

        @Config.Comment("Maximum length (in blocks) a vine can hang")
        @Config.RangeDouble(min = 2.0, max = 30.0)
        @Config.LangKey("hyg.config.vine.maxLength")
        public float maxLength = 15.0f;

        @Config.Comment("Thickness of the vines (leaf size scales with it)")
        @Config.RangeDouble(min = 0.01, max = 0.5)
        @Config.LangKey("hyg.config.vine.thickness")
        public float thickness = 0.05f;

        @Config.Comment("Number of braided strands per vine")
        @Config.RangeInt(min = 1, max = 5)
        @Config.LangKey("hyg.config.vine.strandCount")
        public int strandCount = 2;

        @Config.Comment("Fiber detail level for the stem texture (0 = none, 2 = rich)")
        @Config.RangeInt(min = 0, max = 2)
        @Config.LangKey("hyg.config.vine.fiberDetail")
        public int fiberDetail = 2;

        @Config.Comment("Wind sway strength")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        @Config.LangKey("hyg.config.vine.swayStrength")
        public float swayStrength = 0.3f;
    }

    @Mod.EventBusSubscriber(modid = Tags.MOD_ID)
    private static class EventHandler {
        @SubscribeEvent
        public static void onConfigChanged(final ConfigChangedEvent.OnConfigChangedEvent event) {
            if (event.getModID().equals(Tags.MOD_ID)) {
                ConfigManager.sync(Tags.MOD_ID, Config.Type.INSTANCE);
                VegetationPipeline.reload();
            }
        }
    }
}

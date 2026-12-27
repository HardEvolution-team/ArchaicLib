package com.electrifiedded.archaiclib.haev.client.config;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraftforge.common.config.Config;

@Config(modid = Tags.MOD_ID, name = Tags.MOD_ID + "/world_shaders")
@Config.LangKey("archaiclib.worldShaders")
public class WorldShaders {
    @Config.LangKey("archaiclib.horror")
    public static Horror horror = new Horror();

    public static class Horror {
        @Config.LangKey("archaiclib.horror.enabled")
        public boolean enabled = false;

        @Config.LangKey("archaiclib.horror.quality")
        @Config.Comment("0 = fast, 1 = normal, 2 = high: steps of shadows, fog, clouds and reflections")
        @Config.RangeInt(min = 0, max = 2)
        public int quality = 1;

        @Config.LangKey("archaiclib.horror.brightness")
        @Config.RangeDouble(min = 0.3, max = 3)
        public float brightness = 1;

        @Config.LangKey("archaiclib.horror.contrast")
        @Config.RangeDouble(min = 0, max = 2)
        public float contrast = 1;

        @Config.LangKey("archaiclib.horror.desaturation")
        @Config.RangeDouble(min = 0, max = 1.5)
        public float desaturation = 1;

        @Config.LangKey("archaiclib.horror.fog")
        @Config.RangeDouble(min = 0, max = 3)
        public float fog = 1;

        @Config.LangKey("archaiclib.horror.damp")
        @Config.Comment("How wet the world is without rain")
        @Config.RangeDouble(min = 0, max = 1)
        public float damp = 0.5f;

        @Config.LangKey("archaiclib.horror.reflections")
        @Config.RangeDouble(min = 0, max = 1)
        public float reflections = 1;

        @Config.LangKey("archaiclib.horror.detail")
        @Config.Comment("Relief and grain added to block textures up close")
        @Config.RangeDouble(min = 0, max = 2)
        public float detail = 1;

        @Config.LangKey("archaiclib.horror.dirt")
        @Config.Comment("Stains, grain and dry-weather puddles painted over blocks, 0 = clean textures")
        @Config.RangeDouble(min = 0, max = 1)
        public float dirt = 0;

        @Config.LangKey("archaiclib.horror.farDetail")
        @Config.Comment({"Far terrain of Hydra Dominatus gets coarser where the haze hides its detail anyway: much faster.",
                "0 = leave it as Hydra Dominatus is set, higher = coarser"})
        @Config.RangeDouble(min = 0, max = 2)
        public float farDetail = 1;

        @Config.LangKey("archaiclib.horror.bloom")
        @Config.RangeDouble(min = 0, max = 2)
        public float bloom = 1;

        @Config.LangKey("archaiclib.horror.blood")
        @Config.RangeDouble(min = 0, max = 1)
        public float blood = 1;

        @Config.LangKey("archaiclib.horror.heldLight")
        @Config.Comment("Torches and other glowing blocks light the surroundings when held or dropped")
        public boolean heldLight = true;

        @Config.LangKey("archaiclib.horror.sharpness")
        @Config.RangeDouble(min = 0, max = 2)
        public float sharpness = 1;

        @Config.LangKey("archaiclib.horror.grain")
        @Config.RangeDouble(min = 0, max = 2)
        public float grain = 0.6f;

        @Config.LangKey("archaiclib.horror.vignette")
        @Config.RangeDouble(min = 0, max = 1)
        public float vignette = 0.55f;

        @Config.LangKey("archaiclib.horror.aberration")
        @Config.RangeDouble(min = 0, max = 2)
        public float aberration = 0.6f;
    }
}

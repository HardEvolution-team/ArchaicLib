package com.electrifiedded.archaiclib.haev.client.config;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraftforge.common.config.Config;

/** Texture packs that come with the library, one group of settings for each. */
@Config(modid = Tags.MOD_ID, name = Tags.MOD_ID + "/texture_packs")
@Config.LangKey("archaiclib.texturePacks")
public class TexturePacks {
    @Config.LangKey("archaiclib.gothic")
    public static Gothic gothic = new Gothic();

    public static class Gothic {
        @Config.LangKey("archaiclib.gothic.enabled")
        @Config.Comment("1024x1024 pictures of oak logs and planks, furnaces, crafting tables and torches. Switching it reloads all textures")
        public boolean enabled = false;

        @Config.LangKey("archaiclib.gothic.relief")
        @Config.Comment("Depth of the relief under the Horror shader, 0 = flat")
        @Config.RangeDouble(min = 0, max = 2)
        public float relief = 1;

        @Config.LangKey("archaiclib.gothic.shadows")
        @Config.Comment("The relief casts shadows on itself under the Horror shader")
        public boolean shadows = true;
    }
}

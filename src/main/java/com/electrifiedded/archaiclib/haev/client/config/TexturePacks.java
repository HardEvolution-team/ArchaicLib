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
        @Config.Comment("Gothic pictures for the blocks of the game and of many mods, above all other resource packs. Switching it loads textures and models again")
        public boolean enabled = false;

        @Config.LangKey("archaiclib.gothic.resolution")
        @Config.Comment("Size of the pictures in the block atlas. The Horror shader always draws them with 1024. X1024 needs a lot of memory")
        public Resolution resolution = Resolution.X512;

        @Config.LangKey("archaiclib.gothic.relief")
        @Config.Comment("Depth of the relief under the Horror shader, 0 = flat")
        @Config.RangeDouble(min = 0, max = 2)
        public float relief = 1;

        @Config.LangKey("archaiclib.gothic.shadows")
        @Config.Comment("The relief casts shadows on itself under the Horror shader")
        public boolean shadows = true;
    }

    public enum Resolution {
        X256(256), X512(512), X1024(1024);

        public final int side;

        Resolution(int side) { this.side = side; }
    }
}

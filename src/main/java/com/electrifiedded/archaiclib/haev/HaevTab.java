package com.electrifiedded.archaiclib.haev;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

/** Own creative tab (replaces IC2's tabIC2, so IC2 is not needed at runtime). */
public final class HaevTab {
    private HaevTab() {}

    public static final CreativeTabs TAB = new CreativeTabs("hetsom") {
        @Override
        public ItemStack createIcon() {
            return new ItemStack(Blocks.IRON_BLOCK);
        }
    };

    /** IC2 present at runtime: energy hatches bind to its EnergyNet. */
    public static boolean ic2() {
        return net.minecraftforge.fml.common.Loader.isModLoaded("ic2");
    }
}

package com.electrifiedded.archaiclib.haev.client.config;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.common.config.ConfigElement;
import net.minecraftforge.fml.client.IModGuiFactory;
import net.minecraftforge.fml.client.config.GuiConfig;
import net.minecraftforge.fml.client.config.IConfigElement;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The "Config" button of the mods list (named in {@code @Mod(guiFactory = ...)} of {@code HaevModule}).
 * Shows one category per {@code @Config} class: grass ({@code config/archaiclib/hyg.cfg}) and
 * climate ({@code config/archaiclib/climate.cfg}). "Done" fires {@code OnConfigChangedEvent}; {@code HaevModule}
 * then runs {@code ConfigManager.sync}, which copies the values into the static fields and saves the files.
 *
 * <p>Shader settings are read every frame, so they apply live; only the shadow map size is reallocated
 * on the next frame. Climate edits are applied by {@code ClimateSystem.refresh()} (the master
 * {@code enabled} switch registers/unregisters its handlers).
 */
public class HaevGuiFactory implements IModGuiFactory {

    @Override
    public void initialize(Minecraft mc) {}

    @Override
    public boolean hasConfigGui() { return true; }

    @Override
    public GuiScreen createConfigGui(GuiScreen parent) {
        List<IConfigElement> elements = new ArrayList<>();
        elements.add(ConfigElement.from(com.electrifiedded.archaiclib.hyg.GrassConfig.class));
        elements.add(ConfigElement.from(ClimateConfig.class));
        elements.add(ConfigElement.from(WorldShaders.class));
        elements.add(ConfigElement.from(TexturePacks.class));
        return new GuiConfig(parent, elements, Tags.MOD_ID, false, false,
                I18n.format("archaiclib.config"));
    }

    @Override
    public Set<RuntimeOptionCategoryElement> runtimeGuiCategories() { return null; }
}

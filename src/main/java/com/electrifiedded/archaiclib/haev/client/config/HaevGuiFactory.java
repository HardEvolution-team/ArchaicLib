package com.electrifiedded.archaiclib.haev.client.config;

import com.electrifiedded.archaiclib.config.Modules;
import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.common.config.ConfigElement;
import net.minecraftforge.fml.client.IModGuiFactory;
import net.minecraftforge.fml.client.config.GuiConfig;
import net.minecraftforge.fml.client.config.IConfigElement;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The "Config" button of the mods list: switches of all modules first, then a page of settings for each module that has
 * some. "Done" fires {@code OnConfigChangedEvent}; {@code HaevModule} then copies the values into the {@code @Config}
 * classes and saves the files.
 */
public class HaevGuiFactory implements IModGuiFactory {

    @Override
    public void initialize(Minecraft mc) {}

    @Override
    public boolean hasConfigGui() { return true; }

    @Override
    public GuiScreen createConfigGui(GuiScreen parent) {
        List<IConfigElement> elements = new ArrayList<>(ConfigElement.from(Modules.class).getChildElements());
        // As in the class, by meaning. Forge sorts by name.
        List<String> order = Arrays.stream(Modules.class.getFields()).map(Field::getName).toList();
        elements.sort(Comparator.comparingInt(e -> order.indexOf(e.getName())));
        elements.add(ConfigElement.from(com.electrifiedded.archaiclib.flux.core.FluxConfig.class));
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

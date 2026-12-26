package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Loader;

import java.lang.reflect.Method;

/**
 * The year phase (0 = start of spring … 1) for a world, or NaN when seasons are off. Uses Serene
 * Seasons' calendar through reflection when that mod is installed (no compile dependency), else a
 * plain sine over {@code yearLengthDays} of game time.
 */
public final class SeasonProvider {

    private static Boolean sereneChecked;
    private static Method getSeasonState, getCycleTicks, getCycleDuration;

    private SeasonProvider() {}

    public static double phase(World world) {
        if (!ClimateConfig.modules.seasons) return Double.NaN;
        if (ClimateConfig.seasons.useSereneSeasons && serene()) {
            try {
                Object state = getSeasonState.invoke(null, world);
                double ticks = ((Number) getCycleTicks.invoke(state)).doubleValue();
                double len = ((Number) getCycleDuration.invoke(state)).doubleValue();
                if (len > 0) return (ticks % len) / len;
            } catch (Throwable ignored) {
                // fall through to our own calendar
            }
        }
        double yearTicks = ClimateConfig.seasons.yearLengthDays * 24000.0;
        return (world.getWorldTime() % (long) yearTicks) / yearTicks;
    }

    private static synchronized boolean serene() {
        if (sereneChecked != null) return sereneChecked;
        sereneChecked = false;
        if (!Loader.isModLoaded("sereneseasons")) return false;
        try {
            Class<?> helper = Class.forName("sereneseasons.api.season.SeasonHelper");
            getSeasonState = helper.getMethod("getSeasonState", World.class);
            Class<?> stateCls = Class.forName("sereneseasons.api.season.ISeasonState");
            getCycleTicks = stateCls.getMethod("getSeasonCycleTicks");
            getCycleDuration = stateCls.getMethod("getCycleDuration");
            sereneChecked = true;
        } catch (Throwable t) {
            sereneChecked = false;
        }
        return sereneChecked;
    }
}

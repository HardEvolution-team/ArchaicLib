package com.electrifiedded.archaiclib.haev.api.climate;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraftforge.common.config.Config;

/**
 * Every switch, threshold and calibration constant of the climate / body-temperature system, in one
 * Forge {@link Config} file ({@code config/archaiclib/climate.cfg}). The pure models in this package
 * take the nested category objects as plain parameters, so unit tests build them with {@code new}
 * and never touch Forge.
 *
 * <p><b>Units.</b> Inside the models everything is SI (W, J, m, s, kg); temperatures are carried in
 * °C at the API boundary and converted to Kelvin where a law needs absolute temperature (radiation,
 * vapour pressure). Game-time processes (seasons, rooms, ice) use game ticks; the human body uses
 * real seconds (see {@link Time}).
 *
 * <p><b>Master switch.</b> With {@link #enabled} false the system is fully absent: no event handler
 * is registered, no capability attached, no packet sent, no HUD drawn. The server's value is
 * authoritative and synced to clients on login.
 */
@Config(modid = Tags.MOD_ID, name = Tags.MOD_ID + "/climate", category = "general")
@Config.LangKey("archaiclib.config.climate")
public final class ClimateConfig {

    private ClimateConfig() {}

    @Config.Comment({"Master switch. false = the whole temperature system is OFF: no handlers, no",
            "capabilities, no packets, no HUD, no damage. Safe to flip at any time; player data is kept."})
    public static boolean enabled = false;

    @Config.Comment("Feature modules. Each can be disabled independently of the others.")
    public static Modules modules = new Modules();

    @Config.Comment("Ambient air temperature model (biome calibration, day/night, weather, depth).")
    public static Environment environment = new Environment();

    @Config.Comment("Heat and cold sources near a position (fire, lava, ice...).")
    public static Sources sources = new Sources();

    @Config.Comment("Human body heat balance (two-node core/skin model).")
    public static Body body = new Body();

    @Config.Comment("Armor as clothing.")
    public static Armor armor = new Armor();

    @Config.Comment("Enclosed rooms as single thermal nodes.")
    public static Rooms rooms = new Rooms();

    @Config.Comment("World effects: melting, freezing, crop growth.")
    public static WorldFx world = new WorldFx();

    @Config.Comment("Seasons (own yearly sine, or Serene Seasons if installed).")
    public static Seasons seasons = new Seasons();

    @Config.Comment("Time scaling between game time and the physics.")
    public static Time time = new Time();

    @Config.Comment("Heads-up display.")
    public static Hud hud = new Hud();

    // ------------------------------------------------------------------

    public static final class Modules {
        @Config.Comment("Ambient air temperature (needed by everything else).")
        public boolean environment = true;
        @Config.Comment("Player body temperature, symptoms and damage.")
        public boolean body = true;
        @Config.Comment("Worn armor acts as clothing insulation.")
        public boolean armorInsulation = true;
        @Config.Comment("Enclosed rooms are simulated as heated thermal nodes.")
        public boolean rooms = true;
        @Config.Comment("Melting/freezing/crop growth effects in the world.")
        public boolean worldEffects = true;
        @Config.Comment("Seasonal yearly temperature swing.")
        public boolean seasons = false;
        @Config.Comment("Simple wind model: gives perceived (wind-chill) cold, never changes the air temperature.")
        public boolean wind = true;
        @Config.Comment("Heads-up display of the felt temperature.")
        public boolean hud = true;
        @Config.Comment("Debug: F3 lines, debugger item output, verbose logging.")
        public boolean debug = false;
        @Config.Comment("Temperature damage on Peaceful difficulty.")
        public boolean damageOnPeaceful = false;
    }

    public static final class Environment {
        @Config.Comment({"Vanilla biome temperature -> °C calibration, as 'vanilla=celsius' points (sorted,",
                "linearly interpolated, clamped-slope extrapolation). Vanilla getTemperature(pos) already",
                "cools above Y=64, so no extra altitude lapse is applied."})
        public String[] calibration = {
                "-0.5=-20", "0.0=-8", "0.15=0", "0.3=4", "0.5=9", "0.7=13", "0.8=15",
                "0.95=21", "1.2=26", "1.5=30", "2.0=35"};

        @Config.Comment("Day/night half-amplitude (°C) for a humid biome under a clear sky.")
        @Config.RangeDouble(min = 0, max = 30)
        public double diurnalAmplitude = 5.0;
        @Config.Comment("Extra diurnal amplitude factor for fully dry biomes (desert, savanna, mesa): amp *= 1 + this.")
        @Config.RangeDouble(min = 0, max = 5)
        public double dryDiurnalBoost = 1.3;
        @Config.Comment("Diurnal amplitude multiplier while it rains.")
        @Config.RangeDouble(min = 0, max = 1)
        public double rainDiurnalDamping = 0.4;
        @Config.Comment("Diurnal amplitude reduction next to large water (ocean/river/beach/swamp): amp *= 1 - this.")
        @Config.RangeDouble(min = 0, max = 1)
        public double waterDiurnalDamping = 0.45;
        @Config.Comment("World tick of the daily maximum (6000 = noon, 8000 = 14:00).")
        @Config.RangeInt(min = 0, max = 23999)
        public int diurnalPeakTick = 8000;

        @Config.Comment("Cooling while raining (°C).")
        public double rainCooling = 3.0;
        @Config.Comment("Additional cooling during a thunderstorm (°C).")
        public double thunderCooling = 2.0;

        @Config.Comment("Underground: e-folding depth (blocks below the surface) of the surface signal.")
        @Config.RangeDouble(min = 0.5, max = 100)
        public double undergroundDampingDepth = 6.0;
        @Config.Comment("Caves sit this much below the biome mean (°C).")
        public double caveOffset = 3.0;
        @Config.Comment("Geothermal warming per block below geothermalStartY (°C/block).")
        public double geothermalGradient = 0.1;
        public int geothermalStartY = 48;

        @Config.Comment("Water body baseline (°C) blended with the biome mean for submerged spots.")
        public double waterBaseline = 12.0;
        @Config.Comment("Weight of the biome mean in water temperature (0..1).")
        @Config.RangeDouble(min = 0, max = 1)
        public double waterBiomeWeight = 0.6;
        @Config.Comment("Lava temperature (°C).")
        public double lavaTemperature = 1100.0;

        @Config.Comment({"Dimension profiles 'dimId=mode[:value]'. mode 'biome' = use biome temperatures,",
                "'fixed:°C' = constant air temperature (no day/night/weather). Unlisted dims use 'biome'."})
        public String[] dimensions = {"-1=fixed:45", "1=fixed:-18"};

        @Config.Comment("Ambient cache region size as a power of two (2 = 4x4x4 blocks).")
        @Config.RangeInt(min = 0, max = 4)
        public int cacheRegionShift = 2;
        @Config.Comment("Ambient cache entry lifetime, ticks.")
        @Config.RangeInt(min = 1, max = 1200)
        public int cacheTicks = 40;
    }

    public static final class Sources {
        @Config.Comment("Search radius for heat/cold sources (blocks).")
        @Config.RangeInt(min = 0, max = 12)
        public int radius = 5;
        @Config.Comment("Upper bound of sources considered per sample (nearest first).")
        @Config.RangeInt(min = 1, max = 512)
        public int maxSources = 48;
        @Config.Comment({"Source table 'block_id=tempC,coupling,radiusM,emissivity,areaM2'. coupling = share of",
                "(Tsource - Tair) reaching the air at 0 m; radius = half-distance of that coupling;",
                "emissivity/area drive radiant heat on bodies. Prefix 'material:' for block materials."})
        public String[] table = {
                "material:lava=1100,0.10,1.0,0.90,1.0",
                "material:fire=800,0.08,0.8,0.35,0.8",
                "minecraft:magma=700,0.05,0.8,0.80,1.0",
                "minecraft:lit_furnace=220,0.12,0.8,0.80,0.25",
                "minecraft:torch=120,0.04,0.5,0.30,0.01",
                "minecraft:lit_pumpkin=60,0.03,0.5,0.30,0.05",
                "minecraft:glowstone=40,0.02,0.5,0.50,0.2",
                "minecraft:ice=-5,0.05,0.8,0.95,1.0",
                "minecraft:packed_ice=-12,0.07,0.8,0.95,1.0",
                "minecraft:snow=-3,0.05,0.8,0.95,1.0",
                "minecraft:snow_layer=-1,0.02,0.5,0.95,0.5"};
    }

    public static final class Body {
        @Config.Comment("Body mass, kg.")
        public double massKg = 70.0;
        @Config.Comment("Skin surface area (DuBois), m².")
        public double areaM2 = 1.8;
        @Config.Comment("Tissue specific heat, J/(kg·K).")
        public double specificHeat = 3490.0;
        @Config.Comment("Fraction of the body mass lumped into the core node.")
        @Config.RangeDouble(min = 0.5, max = 0.98)
        public double coreFraction = 0.9;

        @Config.Comment("Resting metabolic heat, W.")
        public double restingMetabolism = 105.0;
        @Config.Comment("Extra metabolic heat while walking, W.")
        public double walkMetabolism = 110.0;
        @Config.Comment("Extra metabolic heat while sprinting, W.")
        public double sprintMetabolism = 550.0;
        @Config.Comment("Extra metabolic heat while swimming, W.")
        public double swimMetabolism = 400.0;
        @Config.Comment("Extra metabolic heat while digging/fighting (arm swing), W.")
        public double workMetabolism = 180.0;
        @Config.Comment("Extra metabolic heat per jump (averaged over the update), W.")
        public double jumpMetabolism = 60.0;
        @Config.Comment("Maximum shivering heat, W.")
        public double maxShivering = 350.0;
        @Config.Comment("Shivering gain per K of core below the set point, W/K.")
        public double shiverCoreGain = 120.0;
        @Config.Comment("Shivering gain per K of skin below 33 °C, W/K.")
        public double shiverSkinGain = 14.0;

        @Config.Comment("Core set point, °C.")
        public double setPointCore = 36.8;
        @Config.Comment("Skin set point, °C.")
        public double setPointSkin = 34.1;
        @Config.Comment("Base clothing (shirt and trousers) worn by everyone, clo.")
        public double baseClothingClo = 0.5;
        @Config.Comment({"Core->skin conductance of fully vasoconstricted tissue (incl. limbs), W/(m²·K).",
                "Gagge's skin-only value is 5.28; whole-body cold-water data needs ~14."})
        public double minTissueConductance = 14.0;
        @Config.Comment("Sweat gain, g/(h·m²·K).")
        public double sweatGain = 170.0;
        @Config.Comment("Radiative heat transfer coefficient, W/(m²·K).")
        public double radiativeH = 4.7;
        @Config.Comment("Convective coefficient in still water, W/(m²·K).")
        public double waterConvectionH = 230.0;
        @Config.Comment("Body projected area for radiant/solar gain, m².")
        public double projectedAreaM2 = 0.6;
        @Config.Comment("Clear-sky solar irradiance at zenith, W/m².")
        public double solarIrradiance = 800.0;
        @Config.Comment("Skin solar absorptivity.")
        public double skinAbsorptivity = 0.7;
        @Config.Comment("Clothing insulation lost when fully wet (0..1).")
        @Config.RangeDouble(min = 0, max = 1)
        public double wetInsulationLoss = 0.7;
        @Config.Comment("Wetting rate in rain per second (fraction of saturation).")
        public double rainWettingRate = 0.01;
        @Config.Comment("Drying rate per second per kW/m² of available evaporative power.")
        public double dryingRate = 0.004;

        @Config.Comment("Body update period, ticks.")
        @Config.RangeInt(min = 1, max = 200)
        public int updateTicks = 20;
        @Config.Comment("Integration sub-steps per update.")
        @Config.RangeInt(min = 1, max = 200)
        public int substeps = 20;

        @Config.Comment("Core °C thresholds: shivering, mild, moderate, severe hypothermia, lethal.")
        public double shiverBelow = 36.0;
        public double mildHypothermiaBelow = 35.0;
        public double moderateHypothermiaBelow = 33.0;
        public double severeHypothermiaBelow = 30.0;
        public double lethalColdBelow = 27.0;
        @Config.Comment("Core °C thresholds: hot, heat exhaustion, heat stroke, lethal.")
        public double hotAbove = 37.8;
        public double heatExhaustionAbove = 39.0;
        public double heatStrokeAbove = 40.0;
        public double lethalHeatAbove = 42.5;
        @Config.Comment("Skin °C below which frostbite damage starts.")
        public double frostbiteSkinBelow = -0.5;
        @Config.Comment("Skin °C above which burns start.")
        public double burnSkinAbove = 48.0;
        @Config.Comment("Hunger exhaustion added per second of full shivering.")
        public double shiverExhaustion = 0.06;
        @Config.Comment("Hunger exhaustion added per second of heavy sweating.")
        public double sweatExhaustion = 0.03;
    }

    public static final class Armor {
        @Config.Comment({"Per armor material 'MATERIAL=clo_per_piece,windFactor,solarFactor,conductive'.",
                "windFactor: share of wind that passes (1 = none blocked). solarFactor multiplies solar",
                "absorption. conductive (true/false): metal bridges heat, losing insulation in the cold."})
        public String[] materials = {
                "LEATHER=0.28,0.35,1.0,false",
                "CHAIN=0.04,1.0,1.1,true",
                "IRON=0.08,0.6,1.35,true",
                "GOLD=0.06,0.6,1.5,true",
                "DIAMOND=0.12,0.5,1.0,false"};
        @Config.Comment("Default clo per piece for unknown (modded) armor.")
        public double defaultClo = 0.10;
        @Config.Comment("Share of the clo a conductive piece loses below 5 °C (0..1).")
        @Config.RangeDouble(min = 0, max = 1)
        public double conductiveColdLoss = 0.8;
        @Config.Comment("Slot weights (head, chest, legs, feet) of a piece's clo.")
        public double[] slotWeights = {0.6, 1.6, 1.1, 0.7};
    }

    public static final class Rooms {
        @Config.Comment("Maximum enclosed air volume (blocks) still treated as a room.")
        @Config.RangeInt(min = 8, max = 8192)
        public int maxVolume = 600;
        @Config.Comment("Snapshot half-extent around the player (blocks).")
        @Config.RangeInt(min = 4, max = 32)
        public int scanRadius = 12;
        @Config.Comment("Run flood fills on a background thread.")
        public boolean async = true;
        @Config.Comment("Inside surface film coefficient, W/(m²·K).")
        public double insideFilmH = 8.0;
        @Config.Comment("Outside surface film coefficient, W/(m²·K).")
        public double outsideFilmH = 25.0;
        @Config.Comment("Air exchange conductance of one open face (door, gap), W/K.")
        public double openingConductance = 180.0;
        @Config.Comment("Effective heat capacity of furnishings + inner wall skin per wall face, J/K.")
        public double wallSkinCapacity = 60000.0;
        @Config.Comment({"Wall materials 'name=k,thicknessM'. name is a block id or 'material:<vanilla>'.",
                "k = thermal conductivity W/(m·K)."})
        public String[] materials = {
                "material:cloth=0.04,1.0", "material:wood=0.13,1.0", "material:rock=1.7,1.0",
                "material:ground=0.9,1.0", "material:grass=0.9,1.0", "material:sand=0.35,1.0",
                "material:clay=1.1,1.0", "material:glass=1.0,1.0", "material:ice=2.2,1.0",
                "material:packed_ice=2.3,1.0", "material:snow=0.12,1.0", "material:crafted_snow=0.2,1.0",
                "material:iron=50.0,1.0", "material:leaves=0.5,1.0", "material:wool=0.04,1.0",
                "minecraft:glass_pane=1.0,0.125", "minecraft:stained_glass_pane=1.0,0.125",
                "minecraft:iron_bars=50.0,0.05", "minecraft:wooden_door=0.13,0.1875",
                "minecraft:spruce_door=0.13,0.1875", "minecraft:birch_door=0.13,0.1875",
                "minecraft:jungle_door=0.13,0.1875", "minecraft:acacia_door=0.13,0.1875",
                "minecraft:dark_oak_door=0.13,0.1875", "minecraft:iron_door=50.0,0.1875",
                "minecraft:trapdoor=0.13,0.1875", "minecraft:iron_trapdoor=50.0,0.1875"};
        @Config.Comment("Fallback conductivity for unknown solid blocks, W/(m·K).")
        public double defaultConductivity = 1.0;
        @Config.Comment({"Heat sources inside a room 'block_id=watts' (or material:...). People add",
                "bodyHeatWatts each."})
        public String[] heaters = {"minecraft:lit_furnace=3000", "material:fire=8000",
                "material:lava=15000", "minecraft:magma=2500", "minecraft:torch=60",
                "minecraft:lit_pumpkin=40", "minecraft:glowstone=30"};
        public double bodyHeatWatts = 100.0;
    }

    public static final class WorldFx {
        @Config.Comment("Melt ice/snow near heat sources.")
        public boolean melting = true;
        @Config.Comment("Freeze still water in strong cold.")
        public boolean freezing = true;
        @Config.Comment("Temperature-dependent crop growth.")
        public boolean crops = true;
        @Config.Comment("Random positions sampled per player per tick for melt/freeze.")
        @Config.RangeInt(min = 0, max = 64)
        public int samplesPerPlayer = 3;
        @Config.Comment("Sample radius around players (blocks).")
        public int sampleRadius = 24;
        @Config.Comment("Air °C above which ice/snow may melt.")
        public double meltAbove = 1.5;
        @Config.Comment("Air °C below which still water may freeze.")
        public double freezeBelow = -3.0;
        @Config.Comment("Crop growth: optimum band (°C) and lethal-ish limits.")
        public double cropMinGrowth = 4.0;
        public double cropOptimumLow = 18.0;
        public double cropOptimumHigh = 30.0;
        public double cropMaxGrowth = 42.0;
        @Config.Comment("Maximum growth-speed multiplier inside the optimum band.")
        public double cropBoost = 1.35;
    }

    public static final class Seasons {
        @Config.Comment("Year length in Minecraft days (own seasons).")
        @Config.RangeInt(min = 4, max = 10000)
        public int yearLengthDays = 96;
        @Config.Comment("Seasonal half-amplitude, °C.")
        public double amplitude = 10.0;
        @Config.Comment("Use Serene Seasons' calendar when the mod is installed.")
        public boolean useSereneSeasons = true;
    }

    public static final class Time {
        @Config.Comment({"Multiplier on real seconds for the human body. 1 = real physiology (the world",
                "itself runs 72x faster; do NOT tie the body to game time or hypothermia takes seconds)."})
        @Config.RangeDouble(min = 0.01, max = 100)
        public double bodyTimeScale = 1.0;
        @Config.Comment({"Real seconds per game tick for slow processes (rooms, seasons, ice).",
                "Vanilla: 1 tick = 3.6 game-seconds (72x)."})
        public double gameSecondsPerTick = 3.6;
    }

    public static final class Hud {
        @Config.Comment("HUD anchor: 0 = above hotbar left, 1 = top left, 2 = top right.")
        @Config.RangeInt(min = 0, max = 2)
        public int anchor = 0;
        public int offsetX = 0;
        public int offsetY = 0;
        @Config.Comment("Show exact numbers only with a thermometer in the inventory.")
        public boolean numbersNeedThermometer = true;
    }
}

package com.electrifiedded.archaiclib.haev.api.climate;

/**
 * The ambient air temperature as an <b>analytic function</b> T(position, time) — O(1), no world
 * scan, no simulation. The world glue samples a handful of cheap values (biome, light, height map,
 * weather, time) into an {@link Inputs} and this class does the physics.
 *
 * <p>Model, in order:
 * <ol>
 *   <li><b>Biome base</b> — vanilla {@code Biome#getTemperature(pos)} through the {@link Calibration}
 *       table. Vanilla already cools that value above Y=64, so no second lapse rate is applied.</li>
 *   <li><b>Season</b> — {@code A·cos(2π(phase − 0.375))}: phase 0 = start of spring, maximum in
 *       mid-summer (Serene Seasons' sub-season layout). Damped near water.</li>
 *   <li><b>Day/night</b> — {@code A_d·cos(2π(t − t_peak)/24000)}; the amplitude grows in dry biomes
 *       (no water vapour to hold the heat at night) and shrinks in rain and next to water.</li>
 *   <li><b>Weather</b> — rain / thunder cooling.</li>
 *   <li><b>Depth</b> — below the surface the surface signal decays as {@code e^(−depth/L)} toward a
 *       stable cave temperature (biome mean minus an offset, plus a geothermal gradient deep down).
 *       Sky exposure keeps an open pit at surface temperature.</li>
 *   <li><b>Submersion</b> — water sits at a damped biome mean (no day/night), never below freezing
 *       while liquid; lava is lava.</li>
 *   <li><b>Dimension profile</b> — a fixed-temperature dimension ignores all of the above.</li>
 * </ol>
 * Nearby heat/cold sources are added on top by {@link HeatSources}; they are the only part that
 * needs a (bounded, cached) block scan.
 */
public final class ClimateModel {

    private ClimateModel() {}

    /** Everything the model needs about one spot, sampled by the caller. */
    public record Inputs(
            double biomeTemperature,   // vanilla Biome#getTemperature(pos)
            double rainfall,           // vanilla Biome#getRainfall() (humidity proxy, 0..1)
            boolean nearWater,         // ocean/river/beach/swamp biome or water adjacent
            long dayTime,              // world time of day, ticks (any value, taken mod 24000)
            double seasonPhase,        // 0..1 year phase, or NaN when seasons are off
            boolean raining,           // it rains (or snows) at this position
            boolean thundering,
            int skyLight,              // 0..15 sky light at the position
            int depthBelowSurface,     // blocks between the position and the height map (>= 0)
            int y,
            boolean inWater,
            boolean inLava,
            DimensionProfile dimension) {}

    /** How a dimension's air temperature is produced. */
    public record DimensionProfile(boolean fixed, double fixedC) {
        public static final DimensionProfile BIOME = new DimensionProfile(false, 0);

        /** Parse {@code "biome"} or {@code "fixed:45"}. Unknown text → {@link #BIOME}. */
        public static DimensionProfile parse(String spec) {
            if (spec == null) return BIOME;
            String s = spec.trim().toLowerCase(java.util.Locale.ROOT);
            if (s.startsWith("fixed")) {
                int c = s.indexOf(':');
                try {
                    return new DimensionProfile(true, c < 0 ? 20 : Double.parseDouble(s.substring(c + 1).trim()));
                } catch (NumberFormatException e) {
                    return BIOME;
                }
            }
            return BIOME;
        }
    }

    /** Dryness 0 (very humid) .. 1 (desert), from vanilla rainfall. */
    public static double dryness(double rainfall) {
        return clamp(1.0 - rainfall / 0.9, 0, 1);
    }

    /** The biome's mean surface temperature, °C (calibrated, no season/day). */
    public static double biomeMean(Inputs in, Calibration cal) {
        return cal.apply(in.biomeTemperature());
    }

    /** Seasonal offset in °C for a phase (NaN → 0). */
    public static double seasonOffset(double phase, double amplitude, boolean nearWater) {
        if (Double.isNaN(phase)) return 0;
        double a = amplitude * (nearWater ? 0.7 : 1.0);
        return a * Math.cos(2 * Math.PI * (phase - 0.375));
    }

    /** Day/night offset in °C. */
    public static double diurnalOffset(Inputs in, ClimateConfig.Environment env) {
        double amp = env.diurnalAmplitude * (1 + env.dryDiurnalBoost * dryness(in.rainfall()));
        if (in.raining()) amp *= env.rainDiurnalDamping;
        if (in.nearWater()) amp *= 1 - env.waterDiurnalDamping;
        double t = Math.floorMod(in.dayTime(), 24000L);
        return amp * Math.cos(2 * Math.PI * (t - env.diurnalPeakTick) / 24000.0);
    }

    /** Air temperature at the sampled spot, °C, without point sources. */
    public static double airTemperature(Inputs in, ClimateConfig.Environment env,
                                        ClimateConfig.Seasons seasons, Calibration cal) {
        if (in.inLava()) return env.lavaTemperature;
        DimensionProfile dim = in.dimension() == null ? DimensionProfile.BIOME : in.dimension();
        if (dim.fixed()) return dim.fixedC();

        double mean = biomeMean(in, cal);
        double season = seasonOffset(in.seasonPhase(), seasons.amplitude, in.nearWater());

        if (in.inWater()) {
            double w = env.waterBiomeWeight;
            double water = w * (mean + 0.5 * season) + (1 - w) * env.waterBaseline;
            return clamp(water, 0.5, 34);
        }

        double surface = mean + season + diurnalOffset(in, env);
        if (in.raining()) surface -= env.rainCooling;
        if (in.thundering()) surface -= env.thunderCooling;

        // Underground: blend toward a stable cave temperature by sky exposure and depth.
        double exposure = clamp(in.skyLight() / 15.0, 0, 1);
        double depthWeight = Math.exp(-Math.max(0, in.depthBelowSurface()) / env.undergroundDampingDepth);
        double w = Math.max(exposure * exposure, depthWeight);
        double cave = mean - env.caveOffset
                + 0.5 * season * Math.exp(-Math.max(0, in.depthBelowSurface()) / 20.0)
                + Math.max(0, env.geothermalStartY - in.y()) * env.geothermalGradient;
        return w * surface + (1 - w) * cave;
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** Crop growth multiplier for an air temperature: 0 outside [min,max], ramps to boost in the optimum band. */
    public static double cropFactor(double t, ClimateConfig.WorldFx c) {
        if (t <= c.cropMinGrowth || t >= c.cropMaxGrowth) return 0;
        if (t < c.cropOptimumLow) return c.cropBoost * (t - c.cropMinGrowth) / (c.cropOptimumLow - c.cropMinGrowth);
        if (t <= c.cropOptimumHigh) return c.cropBoost;
        return c.cropBoost * (c.cropMaxGrowth - t) / (c.cropMaxGrowth - c.cropOptimumHigh);
    }
}

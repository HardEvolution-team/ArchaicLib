package com.electrifiedded.archaiclib.haev.api.thermal;

import java.util.List;

/**
 * Computes the <em>ambient</em> temperature (°C) an item at some spot should relax toward, from a
 * bundle of plain sampled inputs — no World access, so it is fully unit-testable. The world glue
 * ({@code thermal.TemperatureManager}) does the sampling (biome, sky, nearby blocks) and hands the
 * numbers here; this class owns the actual model of "how hot is it here".
 *
 * <p>The model, in order:
 * <ol>
 *   <li><b>Submersion wins.</b> Inside lava → {@link #LAVA_TEMP}. Inside water → the water body's
 *       own temperature (a sunlit sea sits cool, ~12–15 °C, regardless of a hot biome above).</li>
 *   <li><b>Biome base.</b> The vanilla 0..2 biome temperature mapped to °C via {@link #biomeToC}
 *       (snow biomes sub-zero, plains temperate, deserts hot).</li>
 *   <li><b>Sun.</b> A daytime open-sky bump.</li>
 *   <li><b>Point sources.</b> Nearby heat/cold blocks pull the result toward their temperature with
 *       an inverse-square-ish weight (lava, fire, magma, torches heat; ice, snow cool).</li>
 * </ol>
 */
public final class AmbientModel {

    public static final double LAVA_TEMP = 1200.0;
    /** A still water body's baseline before biome tinting — a cool sea/lake. */
    public static final double WATER_BASE_TEMP = 12.0;
    /** Daytime clear-sky solar bump added on top of the biome base. */
    public static final double SUN_BONUS = 6.0;

    private AmbientModel() {}

    /** A nearby block that pushes the local temperature toward {@code temperature} °C. */
    public record Source(double temperature, double weight) {}

    /** Everything the model needs about one spot, sampled from the world by the caller. */
    public record Sample(double biomeTemperature, // vanilla 0..2 biome temp
                         boolean canSeeSky,
                         boolean daytime,
                         boolean inWater,
                         boolean inLava,
                         List<Source> sources) {}

    /** Map a vanilla biome temperature (0..2) to °C: 0.0→-12, 0.8→~6, 1.2→~14, 2.0→~30. */
    public static double biomeToC(double biomeTemp) {
        return -12.0 + 21.0 * biomeTemp;
    }

    /** The ambient temperature at the sampled spot. */
    public static double ambient(Sample s) {
        if (s.inLava()) return LAVA_TEMP;

        // Base from biome + sun.
        double base = biomeToC(s.biomeTemperature());
        if (s.canSeeSky() && s.daytime()) base += SUN_BONUS;

        // Submersion in water pins toward a cool water body (biome nudges it a little).
        if (s.inWater()) {
            base = WATER_BASE_TEMP + 0.25 * (biomeToC(s.biomeTemperature()) - WATER_BASE_TEMP);
        }

        // Blend in point sources: a weighted pull toward each source temperature. The base itself
        // participates with unit weight, so with no sources the result is exactly the base.
        double weightedSum = base;
        double totalWeight = 1.0;
        if (s.sources() != null) {
            for (Source src : s.sources()) {
                double w = Math.max(0, src.weight());
                weightedSum += src.temperature() * w;
                totalWeight += w;
            }
        }
        return weightedSum / totalWeight;
    }

    /**
     * Build a point source with inverse-square distance falloff. {@code distanceSq} is in blocks²;
     * {@code baseWeight} is the pull at 1 block. Beyond the caller's scan radius it isn't created.
     */
    public static Source pointSource(double temperature, double baseWeight, double distanceSq) {
        double w = baseWeight / (1.0 + distanceSq);
        return new Source(temperature, w);
    }
}

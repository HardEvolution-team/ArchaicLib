package com.electrifiedded.archaiclib.haev.api.climate;

/**
 * Small air physics helpers: water vapour pressure, relative humidity from a biome, wind and the
 * perceived ("feels like") temperature. Pure functions, SI units, °C at the boundary.
 */
public final class Atmosphere {

    private Atmosphere() {}

    /** Saturation vapour pressure over water, kPa (Antoine/Tetens form, good from −40 to 100 °C). */
    public static double saturationPressureKPa(double tC) {
        if (tC < 0) {
            // Over ice (Murray): lower than over water below freezing.
            return 0.61078 * Math.exp(21.875 * tC / (tC + 265.5));
        }
        return 0.61078 * Math.exp(17.27 * tC / (tC + 237.3));
    }

    /**
     * Relative humidity (0..1) from the biome rainfall and weather: deserts ~0.15, plains ~0.55,
     * jungles/swamps ~0.85; rain pushes toward saturation.
     */
    public static double relativeHumidity(double rainfall, boolean raining, boolean nearWater) {
        double rh = 0.12 + 0.8 * ClimateModel.clamp(rainfall, 0, 1);
        if (nearWater) rh += 0.08;
        if (raining) rh = Math.max(rh, 0.92);
        return ClimateModel.clamp(rh, 0.05, 1.0);
    }

    /** Partial vapour pressure of the air, kPa. */
    public static double vapourPressureKPa(double airC, double relativeHumidity) {
        return relativeHumidity * saturationPressureKPa(airC);
    }

    /**
     * A simple wind speed (m/s) at a position: calm under cover, a breeze in the open, stronger with
     * altitude and storms. Only used for the perceived temperature and body convection.
     */
    public static double windSpeed(int skyLight, int y, boolean raining, boolean thundering, double gustPhase) {
        if (skyLight < 8) return 0.2 * skyLight / 8.0;
        double exposure = (skyLight - 7) / 8.0;
        double v = 2.5 + Math.max(0, y - 64) * 0.06;
        if (raining) v += 3;
        if (thundering) v += 6;
        v *= 0.75 + 0.5 * (0.5 + 0.5 * Math.sin(gustPhase));
        return v * exposure;
    }

    /**
     * Perceived temperature, °C: the JAG/TI wind-chill index below 10 °C with wind above 4.8 km/h,
     * the Steadman apparent temperature in the warm range. The air temperature itself is unchanged.
     */
    public static double feelsLike(double airC, double windMs, double relativeHumidity) {
        double vKmh = windMs * 3.6;
        if (airC <= 10 && vKmh > 4.8) {
            double p = Math.pow(vKmh, 0.16);
            return 13.12 + 0.6215 * airC - 11.37 * p + 0.3965 * airC * p;
        }
        if (airC >= 20) {
            double e = vapourPressureKPa(airC, relativeHumidity) * 10; // hPa
            return airC + 0.33 * e - 0.70 * windMs - 4.0;
        }
        return airC;
    }
}

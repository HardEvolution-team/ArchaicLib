package com.electrifiedded.archaiclib.haev.api.climate;

import java.util.List;

/**
 * Point heat/cold sources near a position — the only part of the ambient temperature that needs a
 * block scan (bounded radius, nearest-first cap, cached per region by the caller).
 *
 * <p>Two separate effects, because they act on different things:
 * <ul>
 *   <li><b>Air temperature</b>: each source pulls the air toward its own temperature by a coupling
 *       that falls off as {@code c/(1 + (d/r)²)} — a fire warms the room, ice chills the corner.
 *       Contributions add; the result is bounded by the hottest/coldest source so a lava lake can
 *       never make the air hotter than lava.</li>
 *   <li><b>Radiant flux</b> on a body (W/m²): Stefan–Boltzmann exchange
 *       {@code εσ(T_s⁴ − T_body⁴)·F} with a view factor {@code F ≈ A/(π(d² + A/2))} of a source of area
 *       A at distance d. This is why standing three blocks from lava hurts even though the air there
 *       is only warm — radiation, not convection.</li>
 * </ul>
 */
public final class HeatSources {

    public static final double SIGMA = 5.670374419e-8;

    private HeatSources() {}

    /** One kind of source, parsed from the config table. */
    public record Spec(double temperatureC, double coupling, double radiusM, double emissivity, double areaM2) {

        /** Parse {@code "temp,coupling,radius,emissivity,area"}; null if malformed. */
        public static Spec parse(String values) {
            String[] p = values.split(",");
            if (p.length < 3) return null;
            try {
                double t = Double.parseDouble(p[0].trim());
                double c = Double.parseDouble(p[1].trim());
                double r = Double.parseDouble(p[2].trim());
                double e = p.length > 3 ? Double.parseDouble(p[3].trim()) : 0.9;
                double a = p.length > 4 ? Double.parseDouble(p[4].trim()) : 1.0;
                return new Spec(t, c, Math.max(0.05, r), e, a);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    /** A located source: spec plus distance (m) from the sample point. */
    public record Located(Spec spec, double distanceM) {}

    /**
     * Air temperature including sources, °C. {@code baseC} is the source-free air temperature.
     */
    public static double airWithSources(double baseC, List<Located> sources) {
        if (sources == null || sources.isEmpty()) return baseC;
        double delta = 0;
        double hottest = baseC, coldest = baseC;
        for (Located l : sources) {
            Spec s = l.spec();
            double d = l.distanceM() / s.radiusM();
            double f = s.coupling() / (1 + d * d);
            delta += (s.temperatureC() - baseC) * f;
            hottest = Math.max(hottest, s.temperatureC());
            coldest = Math.min(coldest, s.temperatureC());
        }
        return ClimateModel.clamp(baseC + delta, coldest, hottest);
    }

    /** View factor of a source of {@code areaM2} seen from {@code distanceM} (0..1). */
    public static double viewFactor(double areaM2, double distanceM) {
        return Math.min(1.0, areaM2 / (Math.PI * (distanceM * distanceM + areaM2 * 0.5)));
    }

    /**
     * Net radiant flux (W/m², positive = heating) from all sources onto a surface at
     * {@code surfaceC}. Cold sources contribute negative flux (an ice wall chills by radiation).
     */
    public static double radiantFlux(double surfaceC, List<Located> sources) {
        if (sources == null || sources.isEmpty()) return 0;
        double ts = surfaceC + 273.15;
        double ts4 = ts * ts * ts * ts;
        double q = 0;
        for (Located l : sources) {
            Spec s = l.spec();
            double t = s.temperatureC() + 273.15;
            q += s.emissivity() * SIGMA * (t * t * t * t - ts4) * viewFactor(s.areaM2(), l.distanceM());
        }
        return q;
    }
}

package com.electrifiedded.archaiclib.haev.api.explosion.solver;

/**
 * Overpressure as a function of effective path cost (in cells), and the cost of pushing through a cell.
 *
 * <p>The falloff follows the Kinney–Graham free-air blast curve over scaled distance {@code Z}: steep (~1/Z³) close to the
 * charge, flattening to ~1/Z at range. Game distance is mapped onto {@code Z} so the edge of the destruction radius sits at
 * {@link #Z_EDGE}, then normalised so {@code P(radius) = pEdge}; the core is capped at {@code pMax}. Between {@code radius} and
 * {@code 1.25 * radius} the pressure is smoothly cut to zero so soft blocks do not break kilometres away.
 *
 * <p>A cell the wave breaks ({@code P > resistance}) costs {@link #DEBRIS} extra to leave; an intact one costs proportionally
 * to how much stronger it is than the wave, so solid ground absorbs the front within a few cells.
 */
public record PressureModel(float radius, float pMax, float pEdge, float cellSize) {

    public static final float DEBRIS = 0.15f;
    /** Scaled distance (m/kg^1/3) at the edge of the destruction radius. */
    static final double Z_EDGE = 3.0;
    private static final double KG_EDGE = kinneyGraham(Z_EDGE);

    public static PressureModel of(float radiusCells, float cellSize) {
        // pEdge just above stone (6), pMax above obsidian (1200) so the core vaporises everything breakable.
        return new PressureModel(radiusCells, 4000f, 6.5f, cellSize);
    }

    /** Kinney–Graham peak overpressure ratio P/P_atm for scaled distance z. */
    static double kinneyGraham(double z) {
        double a = z / 4.5, b = z / 0.048, c = z / 0.32, d = z / 1.35;
        return 808 * (1 + a * a) / Math.sqrt((1 + b * b) * (1 + c * c) * (1 + d * d));
    }

    /** Path cost beyond which pressure is exactly zero. */
    public float reach() { return radius * 1.25f; }

    public float pressure(float c) {
        if (c >= reach()) return 0f;
        double p = c <= 0 ? pMax : Math.min(pMax, pEdge * kinneyGraham(Z_EDGE * c / radius) / KG_EDGE);
        if (c > radius) {
            double f = 1 - (c - radius) / (0.25 * radius);
            p *= f * f;
        }
        return (float) p;
    }

    public boolean breaks(float pressure, float resistance) { return resistance > 0f && pressure > resistance; }

    /** Extra cost of leaving a cell reached at cost {@code c}. Air is free. */
    public float exitPenalty(float c, float resistance) {
        if (resistance <= 0.01f) return 0f;
        float p = pressure(c);
        if (p > resistance) return DEBRIS;
        // Intact: the stronger the material relative to the wave, the more of the front it eats. Scaled by cell size,
        // since a 10-block cell of stone stops far more than one block.
        return (1f + Math.min(resistance / Math.max(p, 0.05f), 40f)) * Math.max(1f, cellSize * 0.5f);
    }
}

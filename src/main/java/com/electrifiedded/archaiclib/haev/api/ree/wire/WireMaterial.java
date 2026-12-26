package com.electrifiedded.archaiclib.haev.api.ree.wire;

/**
 * The physical identity of a wire <b>type</b> — the two distinct "size" concepts a wire has, plus
 * the thermal constants its segments need. This replaces the old hardcoded global constants so
 * future wire types (thicker gauge, other metals) carry their own numbers.
 *
 * <p><b>Two sizes, never conflated:</b>
 * <ul>
 *   <li>{@link #geometricDiameterM} — the placement/rendering/collision width of a laid strand.
 *       Chosen just under one pixel (1/16 block ≈ 0.0625 m), i.e. ~0.0613 m, so a strand fits
 *       inside a pixel-sized channel with a hair of clearance (which also matters for the
 *       "wires don't auto-fuse" guarantee). Purely geometric; plays no part in the electrical math.</li>
 *   <li>{@link #crossSectionM2} — the conductor area in {@code R = ρ·L/A}. Deliberately NOT derived
 *       from the visual diameter: a full pixel-width strand would be an absurd 6 cm bus bar, so the
 *       default represents a plausible thin copper gauge (1 mm²) instead.</li>
 * </ul>
 *
 * <p>The in-game material is fictional/reskinned but keeps copper's real physics, consistent with
 * the rest of the REE (real ρ, real specific heat, real melting point).
 */
public final class WireMaterial {

    /** Edge length of one wire voxel, m (1/16 block treated as 1/16 m, like {@code IronMaterial}). */
    public static final double VOXEL_SIZE_M = 1.0 / 16.0;

    /** The spool wire: copper-characteristic physics on a fictional skin. */
    public static final WireMaterial COPPER = new WireMaterial(
            "copper",
            1.0 / 16.3,      // geometric diameter: a hair under one pixel
            1e-6,            // 1 mm² electrical cross-section (a plausible thin wire gauge)
            1.68e-8,         // resistivity of copper, Ω·m
            8960.0,          // density, kg/m³
            385.0,           // specific heat, J/(kg·K)
            1085.0,          // melting point, °C (1358 K)
            0.00393, 0xFFB87333);

    public static final WireMaterial ALUMINIUM = new WireMaterial("aluminium", 1.0 / 16.3, 1e-6,
            2.65e-8, 2700.0, 897.0, 660.0, 0.00429, 0xFFC8CCD0);
    public static final WireMaterial NICHROME = new WireMaterial("nichrome", 1.0 / 16.3, 1e-6,
            1.10e-6, 8400.0, 450.0, 1400.0, 0.0004, 0xFF8C8A80);
    public static final WireMaterial STEEL = new WireMaterial("steel", 1.0 / 16.3, 1e-6,
            1.43e-7, 7850.0, 490.0, 1450.0, 0.0050, 0xFF6E7378);
    public static final WireMaterial TUNGSTEN = new WireMaterial("tungsten", 1.0 / 16.3, 1e-6,
            5.60e-8, 19300.0, 134.0, 3422.0, 0.0045, 0xFF9A9A9A);
    public static final WireMaterial TIN = new WireMaterial("tin", 1.0 / 16.3, 1e-6,
            1.09e-7, 7310.0, 228.0, 232.0, 0.0045, 0xFFD8D8D0);

    /** Every built-in material, index = stable id used in NBT/item meta. */
    public static final WireMaterial[] ALL = {COPPER, ALUMINIUM, NICHROME, STEEL, TUNGSTEN, TIN};

    /** Reference temperature of {@link #resistivityOhmM}, °C. */
    public static final double REFERENCE_C = 20.0;

    public static WireMaterial byIndex(int i) { return i >= 0 && i < ALL.length ? ALL[i] : COPPER; }

    public int index() {
        for (int i = 0; i < ALL.length; i++) if (ALL[i] == this) return i;
        return 0;
    }

    private final String id;
    private final double geometricDiameterM;
    private final double crossSectionM2;
    private final double resistivityOhmM;
    private final double densityKgM3;
    private final double specificHeatJPerKgK;
    private final double meltingPointC;
    private final double tempCoefficient;
    private final int color;

    public WireMaterial(String id, double geometricDiameterM, double crossSectionM2,
                        double resistivityOhmM, double densityKgM3,
                        double specificHeatJPerKgK, double meltingPointC) {
        this(id, geometricDiameterM, crossSectionM2, resistivityOhmM, densityKgM3, specificHeatJPerKgK,
                meltingPointC, 0.0, 0xFFB87333);
    }

    public WireMaterial(String id, double geometricDiameterM, double crossSectionM2,
                        double resistivityOhmM, double densityKgM3,
                        double specificHeatJPerKgK, double meltingPointC, double tempCoefficient, int color) {
        this.tempCoefficient = tempCoefficient;
        this.color = color;
        this.id = id;
        this.geometricDiameterM = geometricDiameterM;
        this.crossSectionM2 = crossSectionM2;
        this.resistivityOhmM = resistivityOhmM;
        this.densityKgM3 = densityKgM3;
        this.specificHeatJPerKgK = specificHeatJPerKgK;
        this.meltingPointC = meltingPointC;
    }

    /** Type identifier ("copper" today). */
    public String id() { return id; }

    /** Placement/rendering diameter of a strand, m — visual only, never used for resistance. */
    public double geometricDiameterM() { return geometricDiameterM; }

    /** Physical diameter of the metal itself (round conductor of {@link #crossSectionM2}), m — its cooling skin. */
    public double conductorDiameterM() { return 2 * Math.sqrt(crossSectionM2 / Math.PI); }

    /** Electrical cross-sectional area A for {@code R = ρ·L/A}, m². */
    public double crossSectionM2() { return crossSectionM2; }

    /** Resistivity ρ, Ω·m. */
    public double resistivityOhmM() { return resistivityOhmM; }

    /** Density, kg/m³ (segment mass from volume × density). */
    public double densityKgM3() { return densityKgM3; }

    /** Specific heat capacity c, J/(kg·K). */
    public double specificHeatJPerKgK() { return specificHeatJPerKgK; }

    /** Linear temperature coefficient α of resistivity, 1/K: ρ(T) = ρ₀·(1 + α·(T − 20 °C)). */
    public double tempCoefficient() { return tempCoefficient; }

    /** ARGB render colour of the bare metal. */
    public int color() { return color; }

    /** Resistivity at {@code tempC}, Ω·m (never below 5% of ρ₀ for very cold extrapolation). */
    public double resistivityAt(double tempC) {
        return resistivityOhmM * Math.max(0.05, 1 + tempCoefficient * (tempC - REFERENCE_C));
    }

    /** {@code ρ(T)·L/A}. */
    public double resistanceOfSegment(double lengthM, double tempC) {
        return resistivityAt(tempC) * lengthM / crossSectionM2;
    }

    /** Melting point, °C — above it the segment fails and is removed. */
    public double meltingPointC() { return meltingPointC; }

    /**
     * Resistance of one segment of this wire, {@code lengthM} metres long: {@code ρ·L/A}. For the
     * voxel-traversal spool wire every segment is exactly one pixel step ({@link #VOXEL_SIZE_M});
     * length is a per-segment parameter rather than a global assumption so future non-grid-aligned
     * wire types can carry their own true lengths.
     */
    public double resistanceOfSegment(double lengthM) {
        return resistivityOhmM * lengthM / crossSectionM2;
    }

    /** Mass of one segment, kg = ρ_material · (A · length). */
    public double massOfSegment(double lengthM) {
        return densityKgM3 * crossSectionM2 * lengthM;
    }
}

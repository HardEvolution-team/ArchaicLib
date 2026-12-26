package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

/**
 * The magnetic and thermal constants of soft iron — the one ferromagnetic material the Realistic
 * Energy Engine models today. These are the calibration knobs (ponytail: this is where the physics
 * is tuned) for everything the {@link Magnetics} formulas derive: inductance, field, core losses,
 * and melting. All values are SI and taken from the physics reference; a few (the Steinmetz
 * coefficients, the pixel geometry) are deliberately rounded engineering figures, not lab-exact.
 *
 * <p>Hardcoded to iron on purpose — a full material table (steel/ferrite/neodymium) is a one-record
 * extension when it's wanted, but nothing here assumes more than one material.
 */
public final class IronMaterial {

    private IronMaterial() {}

    /** Magnetic constant μ₀ (vacuum permeability), H/m. */
    public static final double MU0 = 1.25663706127e-6;

    /**
     * Relative permeability μr of soft iron (unsaturated). Real soft iron reaches a few thousand;
     * 4000 is a representative mid value. This is the strongest multiplier on inductance and field.
     */
    public static final double MU_R = 4000.0;

    /** Saturation flux density Bs, tesla — B is clipped here so a big current can't give absurd force. */
    public static final double B_SAT = 2.0;

    /** Electrical resistivity ρ, Ω·m (drives eddy-current loss ∝ 1/ρ). */
    public static final double RESISTIVITY = 9.7e-8;

    /** Density, kg/m³ (for heat capacity of a core volume). */
    public static final double DENSITY = 7870.0;

    /** Specific heat capacity, J/(kg·K). */
    public static final double SPECIFIC_HEAT = 449.0;

    /** Melting point, °C — reaching this turns the iron voxels to lava. */
    public static final double MELTING_POINT_C = 1538.0;

    /**
     * Curie temperature, °C. Above it iron loses its ferromagnetism (μr → 1): the core stops
     * AMPLIFYING the field long before melting (attraction dies, amplification dies), but induction
     * MELTING continues — real furnaces work above Curie on the coil's own field, and so does ours
     * (see the induction-coupling floor in {@code ReeNetworkManager}). A natural difficulty step,
     * not a wall.
     */
    public static final double CURIE_POINT_C = 770.0;

    /** Steinmetz hysteresis coefficient k_h, J/(m³·Tⁿ) — engineering figure for electrical steel. */
    public static final double STEINMETZ_KH = 150.0;

    /** Steinmetz exponent n (typically 1.6–2.5); the classic 1.6 works well for iron ~0.3–1.2 T. */
    public static final double STEINMETZ_N = 1.6;

    /** Electrical conductivity σ = 1/ρ, S/m — the σ in the eddy-loss form. */
    public static final double CONDUCTIVITY = 1.0 / RESISTIVITY;

    /**
     * Skin depth δ of an AC field penetrating solid iron, metres: {@code δ = √(2ρ / (ω·μ0·μr))}.
     * This is the correct "effective thickness" for eddy loss in a <b>solid</b> core (the one players
     * build — they stack iron pixels, they don't laminate sheets). Using the laminated-sheet formula
     * with a fixed t = 0.5 mm was the calibration bug that made core loss thousands of times too
     * small: a real solid iron bar at 50 Hz only lets the field in to δ ≈ 0.6 mm, but it does so
     * across its <em>whole cross-section</em>, dissipating real induction-furnace heat.
     *
     * <p>The reference's form is P_e = (π²/6)·Bm²·f²·σ·t²·V with t the lamination thickness. For a
     * solid core we substitute t → δ(f), which also makes the loss grow as ~f^1.5 (skin effect
     * softening the f² rise at high frequency, exactly as the reference notes).
     */
    public static double skinDepth(double frequencyHz, double muR) {
        if (frequencyHz <= 0) return Double.POSITIVE_INFINITY; // DC: field fills the whole core
        double omega = 2.0 * Math.PI * frequencyHz;
        return Math.sqrt(2.0 * RESISTIVITY / (omega * MU0 * muR));
    }

    /** Eddy-current loss coefficient k_e = (π²/6)·σ (the t²·V factor is applied per-core in Magnetics). */
    public static final double EDDY_KE = (Math.PI * Math.PI / 6.0) * CONDUCTIVITY;

    /**
     * Convective heat-transfer coefficient of a hot core in still air, W/(m²·K) — the h in Newton's
     * law of cooling. Sets a core's thermal resistance {@code R_th = 1/(h·A_surface)}: how hot a
     * given loss power can actually make it. Radiative cooling (∝ T⁴, which would cap real iron far
     * below melting at these surface areas) is deliberately not modelled — it's the gameplay lever
     * that lets an induction furnace reach 1538 °C at all (ponytail: add σ·ε·A·(T⁴−T₀⁴) if melting
     * should be harder).
     */
    public static final double CONVECTION_H = 8.0;

    /**
     * Effective coupling coefficient k between two windings sharing one core: tight, like a real
     * transformer on a common ferromagnetic core (0.95…0.99). Sets the mutual inductance
     * {@code M = k·√(L1·L2)}.
     */
    public static final double CORE_COUPLING = 0.97;

    /** The physical edge length of one voxel, m (1/16 of a block treated as ~1 m). */
    public static final double VOXEL_SIZE = 1.0 / 16.0;
}

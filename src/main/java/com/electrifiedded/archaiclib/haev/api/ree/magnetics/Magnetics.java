package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

/**
 * Pure magnetics — no World, no MC types, fully unit-testable. Every formula here comes straight from
 * the physics reference (sections on inductance, the field of a solenoid, and core losses); the only
 * game-facing liberties are clipping B at saturation and fading the permeability out above the Curie
 * point, both of which are real effects that also happen to keep the numbers sane.
 *
 * <p>Units are SI throughout: metres, tesla, henries, watts, °C.
 */
public final class Magnetics {

    private Magnetics() {}

    /**
     * Effective relative permeability at a core temperature. Below the Curie point it's the material's
     * full {@link IronMaterial#MU_R}; approaching Curie it fades linearly to ~1 (paramagnetic), so a
     * core heated toward melting stops amplifying the field — the physical reason an induction furnace
     * doesn't run away to infinity.
     */
    /**
     * Effective relative permeability at a core temperature. Real iron holds nearly its full μr until
     * it gets close to the Curie point, then drops sharply to ~1 (paramagnetic). Modelled as a plateau
     * up to {@code FADE_START·Curie}, then a linear fade to 1 at Curie — so a core only stops
     * amplifying when it's genuinely hot, the physical reason an induction furnace self-limits.
     */
    public static double permeabilityAt(double coreTempC) {
        double curie = IronMaterial.CURIE_POINT_C;
        double fadeStart = 0.6 * curie;               // full strength up to here
        if (coreTempC <= fadeStart) return IronMaterial.MU_R;
        if (coreTempC >= curie) return 1.0;
        double t = (coreTempC - fadeStart) / (curie - fadeStart); // 0..1 across the fade band
        return 1.0 + (IronMaterial.MU_R - 1.0) * (1.0 - t);
    }

    /**
     * Inductance of a solenoid: {@code L = μ0·μr·N²·S / l}. The {@code N²} is why turns dominate and the
     * core (μr) is the next strongest lever. Zero turns or zero length ⇒ no inductance.
     *
     * @param turns        number of winding turns N (may be fractional — a partial wrap)
     * @param crossSectionM2 core cross-sectional area S, m²
     * @param lengthM      solenoid length l, m
     * @param muR          effective relative permeability (use {@link #permeabilityAt})
     */
    public static double inductance(double turns, double crossSectionM2, double lengthM, double muR) {
        if (lengthM <= 0 || crossSectionM2 <= 0) return 0;
        return IronMaterial.MU0 * muR * turns * turns * crossSectionM2 / lengthM;
    }

    /** Mutual inductance of two windings on a shared core: {@code M = k·√(L1·L2)}. */
    public static double mutualInductance(double l1, double l2, double coupling) {
        return coupling * Math.sqrt(Math.max(0, l1) * Math.max(0, l2));
    }

    /** Magnetic field intensity of a solenoid, {@code H = N·I / l} (A/m). */
    public static double fieldIntensity(double turns, double current, double lengthM) {
        if (lengthM <= 0) return 0;
        return turns * current / lengthM;
    }

    /**
     * Flux density with <b>saturation</b>: {@code B = Bsat·tanh(μ0·μr·H / Bsat)}. Real cores don't
     * have unlimited B for unlimited H — B asymptotically approaches the material's saturation flux
     * density {@link IronMaterial#B_SAT} as H grows, so extra current barely raises B past that
     * point (the smooth tanh form is the standard engineering approximation of the knee). The old
     * hard clip had a discontinuous derivative at Bsat and over-reported force just below it; the
     * tanh curve rolls off gradually, exactly like a real magnetization curve.
     */
    public static double fluxDensity(double fieldIntensityH, double muR) {
        double bLin = IronMaterial.MU0 * muR * fieldIntensityH;
        return IronMaterial.B_SAT * Math.tanh(bLin / IronMaterial.B_SAT);
    }

    /**
     * Hysteresis loss power (Steinmetz): {@code P_h = k_h · f · Bm^n · V}, watts. Grows linearly with
     * frequency, so DC (f = 0) has none — a DC electromagnet doesn't heat its core this way.
     */
    public static double hysteresisLoss(double frequencyHz, double peakB, double volumeM3) {
        if (frequencyHz <= 0) return 0;
        return IronMaterial.STEINMETZ_KH * frequencyHz
                * Math.pow(Math.abs(peakB), IronMaterial.STEINMETZ_N) * volumeM3;
    }

    /**
     * Eddy-current loss power in a <b>solid</b> iron core, watts. A player-built core has no
     * laminations, so the thin-sheet form {@code P_e = (π²/6)·Bm²·f²·σ·t²·V_eff} applies with the
     * sheet thickness replaced by how far the field actually penetrates — two regimes, crossed by
     * the skin depth {@code δ} ({@link IronMaterial#skinDepth}):
     * <ul>
     *   <li><b>Field fills the cross-section</b> ({@code δ ≥ a}, low frequency or a thin core):
     *       {@code t = a}, the conducting volume is the whole core — the classic solid-bar loss,
     *       {@code ∝ f²·a²·V}. (This is why real transformers laminate: a solid bar's big eddy
     *       loops dissipate far more than thin sheets' small ones.)</li>
     *   <li><b>Skin regime</b> ({@code δ ≪ a}, high frequency): the field only enters a δ-thick
     *       shell around the cross-section's perimeter, so {@code t = δ} and the conducting volume
     *       is that shell over the core length. Net scaling softens to {@code ∝ √f} — the skin
     *       effect the reference notes.</li>
     * </ul>
     * At DC there is no changing flux, hence no eddy loss at all — a DC electromagnet doesn't heat
     * its core this way. This is the dominant heat in an induction furnace and why high-frequency
     * AC melts iron far faster than mains frequency.
     *
     * @param crossSectionM2 the core's cross-sectional area S, m²
     * @param lengthM        the core length l, m
     * @param muR            effective relative permeability (use {@link #permeabilityAt})
     */
    public static double eddyLoss(double frequencyHz, double peakB,
                                  double crossSectionM2, double lengthM, double muR) {
        if (frequencyHz <= 0 || crossSectionM2 <= 0 || lengthM <= 0) return 0;
        double a = Math.sqrt(crossSectionM2 / Math.PI);        // cross-section half-thickness
        double delta = Math.min(IronMaterial.skinDepth(frequencyHz, muR), a);
        // Conducting shell: the full cross-section if the field penetrates it, else a δ-thick ring
        // around the perimeter (square-cross-section perimeter = 4·√S); always spans the length.
        double shellArea = delta >= a ? crossSectionM2
                                      : Math.min(crossSectionM2, 4.0 * Math.sqrt(crossSectionM2) * delta);
        double vEff = shellArea * lengthM;
        return IronMaterial.EDDY_KE * peakB * peakB * frequencyHz * frequencyHz * delta * delta * vEff;
    }

    /**
     * Total core loss = hysteresis + eddy, watts. This is the heat an AC-driven iron core dissipates.
     * Hysteresis acts on the full volume; eddy acts on the penetrated shell.
     */
    public static double coreLoss(double frequencyHz, double peakB, double volumeM3,
                                  double crossSectionM2, double lengthM, double muR) {
        return hysteresisLoss(frequencyHz, peakB, volumeM3)
                + eddyLoss(frequencyHz, peakB, crossSectionM2, lengthM, muR);
    }

    /**
     * Temperature rise of a core volume absorbing {@code energyJoules} of heat: {@code ΔT = Q /
     * (m·c)} with {@code m = ρ·V}. Used to integrate core-loss power into a running core temperature.
     */
    public static double temperatureRise(double energyJoules, double volumeM3) {
        double mass = IronMaterial.DENSITY * volumeM3;
        if (mass <= 0) return 0;
        return energyJoules / (mass * IronMaterial.SPECIFIC_HEAT);
    }

    /**
     * Field magnitude outside a finite pole, modelled as a softened magnetic dipole. At the pole
     * radius it equals {@code poleFluxB}; farther away it falls as {@code 1/r³}. The radius clamp
     * prevents a point-pole singularity while preserving the finite pole-face field used by the
     * force equation.
     */
    public static double poleField(double poleFluxB, double poleAreaM2, double distanceM) {
        if (poleAreaM2 <= 0 || distanceM < 0) return 0;
        double radius = Math.sqrt(poleAreaM2 / Math.PI);
        if (radius <= 0) return 0;
        double effectiveDistance = Math.max(distanceM, radius);
        return Math.abs(poleFluxB) * Math.pow(radius / effectiveDistance, 3.0);
    }

    /**
     * Attractive force of a magnetized pole face: {@code F = B²·A / (2·μ0)}, newtons. The caller
     * supplies the local pole field (use {@link #poleField} away from the core) and turns it into
     * entity acceleration through {@code a=F/m}.
     */
    public static double attractionForce(double fluxDensityB, double poleAreaM2) {
        return fluxDensityB * fluxDensityB * poleAreaM2 / (2.0 * IronMaterial.MU0);
    }
}

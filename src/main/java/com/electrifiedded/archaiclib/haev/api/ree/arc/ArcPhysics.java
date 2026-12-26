package com.electrifiedded.archaiclib.haev.api.ree.arc;

/**
 * Pure physics of electrical discharge — breakdown of air and water, corona, arcs, leakage and
 * electric shock. No Minecraft types; SI units throughout (V, A, Ω, m, Pa, K, W).
 *
 * <ul>
 *   <li><b>Paschen's law</b> for the uniform-field breakdown voltage of a gas gap:
 *       {@code V_b = B·p·d / (ln(A·p·d) − ln(ln(1 + 1/γ)))}, air A = 11.25 /(Pa·m), B = 273.8 V/(Pa·m),
 *       γ = 0.01. Corrected for relative air density δ (pressure, temperature) and humidity. Below the
 *       Paschen minimum (~327 V for air) nothing breaks down; long gaps tend to ~3 MV/m · δ, and gaps
 *       longer than ~0.5 m switch to leader propagation (~0.5 MV/m) — real long-spark behaviour.</li>
 *   <li><b>Peek's law</b> for corona onset on a thin (bare) conductor of radius r:
 *       {@code E_c = 3.1 MV/m · δ · (1 + 0.308/√(δ·r[cm]))}, onset voltage {@code E_c·r·ln(d/r)}.</li>
 *   <li><b>Ayrton's equation</b> for a burning arc of length l carrying I:
 *       {@code V = A + B·l + (C + D·l)/I} — a negative-resistance V–I curve; the arc goes out when the
 *       current falls below {@link #ARC_MIN_CURRENT} or the circuit can no longer supply the voltage.</li>
 *   <li><b>Water</b>: conductivity (fresh ≈ 0.005 S/m, sea ≈ 5 S/m), spreading resistance of a small
 *       electrode {@code R = 1/(4πσa)}; breakdown strength of water ~ 65 MV/m (pulsed), so in practice
 *       water conducts (leaks) long before it sparks.</li>
 *   <li><b>Shock</b>: body resistance ~1–2 kΩ dry hand-to-feet, ~300 Ω wet/immersed; IEC 60479
 *       thresholds — 0.5 mA perception, 10 mA let-go, 30 mA+ ventricular fibrillation risk.</li>
 * </ul>
 */
public final class ArcPhysics {

    private ArcPhysics() {}

    public static final double P0 = 101_325.0;
    public static final double T0_K = 293.15;

    /** Paschen constants for air. */
    public static final double A_AIR = 11.25;     // 1/(Pa·m)
    public static final double B_AIR = 273.75;    // V/(Pa·m)
    public static final double GAMMA = 0.01;

    /** Long gaps: streamer field and leader field, V/m at δ = 1. */
    public static final double STREAMER_FIELD = 3.0e6;
    public static final double LEADER_FIELD = 0.5e6;
    public static final double LEADER_GAP_M = 0.5;

    /**
     * Ayrton coefficients for copper electrodes in free-burning air arcs, fitted to two ends of the
     * real range: a 30 mA neon-sign-transformer arc (Jacob's ladder) needs ~30 kV/m of column and
     * breaks at ~0.4 m on 15 kV; a 10 A+ power arc runs at ~1–2 kV/m with ~20 V of electrode falls.
     */
    public static final double AYRTON_A = 20.0;      // V   (cathode + anode fall)
    public static final double AYRTON_B = 1000.0;    // V/m (high-current column gradient)
    public static final double AYRTON_C = 15.0;      // W   (V·A)
    public static final double AYRTON_D = 900.0;     // W/m (low-current column: E ≈ B + D/I)
    /** Below this current the channel cannot stay thermally ionised (glow → arc transition). */
    public static final double ARC_MIN_CURRENT = 0.015;
    /**
     * An established, thermally ionised column only goes dark below this instantaneous current: an AC
     * arc rides through its current zeros on the hot channel instead of re-breaking the gap.
     */
    public static final double ARC_HOLD_CURRENT = 0.002;
    /** Fraction of the cold breakdown a spark channel re-strikes at right after it quenched. */
    public static final double SPARK_RESTRIKE_FRACTION = 0.6;
    /** Recovery time constant of a quenched spark channel, s. */
    public static final double SPARK_RECOVERY_S = 3e-4;
    /**
     * Crest factor (peak/RMS of the window's current) above which the current was one capacitor dump,
     * not a sustained arc: a spark. A sine has 1.41, a burning AC arc ~2, a single discharge ≫ 5.
     */
    public static final double SPARK_CREST = 5.0;
    /** Physical radius of a bare rod/wire electrode for breakdown and corona, m. */
    public static final double ELECTRODE_RADIUS = 0.004;

    public static final double WATER_FRESH_S_PER_M = 0.005;
    public static final double WATER_SEA_S_PER_M = 5.0;

    /** Relative air density δ = (p/p0)·(T0/T). */
    public static double airDensity(double pressurePa, double tempC) {
        return (pressurePa / P0) * (T0_K / (tempC + 273.15));
    }

    /** Barometric pressure at height {@code yMetres} above sea level (y=63 in Minecraft). */
    public static double pressureAt(double heightAboveSeaM) {
        return P0 * Math.exp(-heightAboveSeaM / 8434.0);
    }

    /**
     * Paschen breakdown voltage (V) of a gap {@code d} m at pressure {@code p} Pa. Returns +∞ left of
     * the Paschen curve's validity (A·p·d too small: no avalanche possible).
     */
    public static double paschen(double pressurePa, double gapM) {
        double pd = pressurePa * gapM;
        double denom = Math.log(A_AIR * pd) - Math.log(Math.log(1 + 1 / GAMMA));
        if (denom <= 0.05) return Double.POSITIVE_INFINITY;
        return B_AIR * pd / denom;
    }

    /** The Paschen minimum voltage (≈327 V for air). */
    public static double paschenMinimum() {
        // d(V)/d(pd) = 0 at A·pd = e·ln(1+1/γ)
        double pd = Math.E * Math.log(1 + 1 / GAMMA) / A_AIR;
        return paschen(pd, 1.0);
    }

    /**
     * Breakdown voltage (V) of an air gap of {@code gapM} between conductors, including density,
     * humidity ({@code absHumidity} g/m³; humid air is slightly stronger in uniform fields) and long-gap
     * leader propagation.
     */
    public static double airBreakdown(double gapM, double pressurePa, double tempC, double absHumidity) {
        if (gapM <= 0) return 0;
        double delta = airDensity(pressurePa, tempC);
        double v = paschen(pressurePa * (T0_K / (tempC + 273.15)), gapM);
        double humidity = 1 + 0.002 * (absHumidity - 11.0);
        v *= Math.max(0.9, Math.min(1.1, humidity));
        if (gapM > LEADER_GAP_M) {
            double leader = STREAMER_FIELD * delta * LEADER_GAP_M + LEADER_FIELD * delta * (gapM - LEADER_GAP_M);
            v = Math.min(v, leader);
        }
        return v;
    }

    /** Field enhancement at a thin bare conductor (radius r) facing a plane at distance d. */
    public static double fieldEnhancement(double radiusM, double gapM) {
        if (radiusM <= 0 || gapM <= radiusM) return 1;
        return (gapM / radiusM) / Math.log(gapM / radiusM + 1);
    }

    /**
     * Breakdown of a rod–rod / rod–plane gap (thin conductors): short gaps behave like the uniform
     * field (Paschen); from a centimetre on, streamers from the stressed electrode bridge the gap at
     * the empirical ~25 kV + 500 kV/m of 50 Hz rod-gap tables (10 cm ≈ 75 kV, 1 m ≈ 0.5 MV,
     * 2 m ≈ 1 MV), scaled by air density.
     */
    public static double rodGapBreakdown(double gapM, double radiusM, double pressurePa, double tempC,
                                         double absHumidity) {
        double uniform = airBreakdown(gapM, pressurePa, tempC, absHumidity);
        double delta = airDensity(pressurePa, tempC);
        double rod = (25e3 + 500e3 * gapM) * delta;
        return Math.max(paschenMinimum(), Math.min(uniform, rod));
    }

    /** Peek's corona onset field at the surface of a conductor of radius r (m), V/m. */
    public static double peekField(double radiusM, double delta) {
        return 3.1e6 * delta * (1 + 0.308 / Math.sqrt(delta * radiusM * 100));
    }

    /** Corona onset voltage of a conductor of radius r at distance d from the return conductor. */
    public static double coronaOnset(double radiusM, double gapM, double delta) {
        if (gapM <= radiusM) return Double.POSITIVE_INFINITY;
        return peekField(radiusM, delta) * radiusM * Math.log(gapM / radiusM);
    }

    /** Corona power loss (Peek, simplified), W per metre of conductor above onset. */
    public static double coronaLossPerMetre(double volts, double onsetVolts, double radiusM, double gapM) {
        if (volts <= onsetVolts) return 0;
        double kv = (volts - onsetVolts) / 1000.0;
        return 2.4e-4 * Math.sqrt(radiusM / gapM) * kv * kv * 50 * 1000; // 50 Hz-equivalent scaling
    }

    /** Arc voltage (V) by Ayrton for an arc of length {@code lengthM} carrying {@code amps}. */
    public static double arcVoltage(double lengthM, double amps) {
        double i = Math.max(amps, 1e-3);
        return AYRTON_A + AYRTON_B * lengthM + (AYRTON_C + AYRTON_D * lengthM) / i;
    }

    /**
     * Dielectric recovery time constant of an extinguished channel, s: the hot, ionised column
     * re-strikes at a fraction of the cold breakdown for a while (why an AC arc re-ignites every
     * half-cycle and a multiplier's spark train is faster than its RC alone suggests).
     */
    public static double recoverySeconds(double amps) {
        return Math.max(2e-4, Math.min(5e-3, 1.5e-3 * Math.cbrt(Math.max(1e-3, amps) / 0.03)));
    }

    /**
     * The circuit element of a discharge channel of {@code lengthM} across a gap that breaks down at
     * {@code breakdownVolts}, in series with {@code extraOhms} of path (water, char, earth), burning
     * at {@code initialAmps} at the start of the window (0: cold, must break down first).
     */
    public static com.electrifiedded.archaiclib.haev.api.ree.circuit.Component.SparkGap gap(double breakdownVolts, double lengthM,
                                                                          double extraOhms, double initialAmps) {
        double l = Math.max(1e-4, lengthM);
        double vb = Math.max(paschenMinimum(), breakdownVolts);
        boolean burning = initialAmps > 0;
        // A thermally ionised arc column re-strikes at a little over its own burning voltage; the thin
        // channel of a single spark only keeps residual ions — about half the cold strength comes
        // straight back and the rest within a fraction of a millisecond.
        double hot = burning ? (AYRTON_A + AYRTON_B * l) * 1.5 + 50 : SPARK_RESTRIKE_FRACTION * vb;
        return new com.electrifiedded.archaiclib.haev.api.ree.circuit.Component.SparkGap(0, 0, vb,
                AYRTON_A + AYRTON_B * l, AYRTON_C + AYRTON_D * l, Math.max(0, extraOhms),
                burning ? ARC_HOLD_CURRENT : ARC_MIN_CURRENT,
                burning ? recoverySeconds(initialAmps) : SPARK_RECOVERY_S, hot, Math.max(0, initialAmps));
    }

    /** Equivalent (secant) resistance of a burning arc, Ω. */
    public static double arcResistance(double lengthM, double amps) {
        double i = Math.max(amps, ARC_MIN_CURRENT);
        return arcVoltage(lengthM, i) / i;
    }

    /**
     * Minimum source voltage that can sustain an arc of {@code lengthM} through a series resistance
     * {@code seriesOhms}: the tangent condition of the load line on Ayrton's curve. Above it an arc
     * can burn; below it the arc is unstable and goes out.
     */
    public static double sustainVoltage(double lengthM, double seriesOhms) {
        double a = AYRTON_A + AYRTON_B * lengthM, c = AYRTON_C + AYRTON_D * lengthM;
        if (seriesOhms <= 0) return a;
        return a + 2 * Math.sqrt(c * seriesOhms);
    }

    /** Column field of a burning arc (V/m) at current I — falls with current (negative V–I). */
    public static double columnField(double amps) {
        return AYRTON_B + AYRTON_D / Math.max(amps, 1e-3);
    }

    /**
     * Rise speed (m/s) of a free-burning arc column: buoyancy of the hot channel (~5 000–20 000 K) in
     * cold air scales with the cube root of the heat released per metre (plume theory), ~1 m/s for a
     * 30 mA ladder arc (≈1 kW/m), a few m/s for power arcs.
     */
    public static double riseSpeed(double wattsPerMetre) {
        return Math.max(0.25, Math.min(4.5, 0.8 * Math.cbrt(Math.max(0, wattsPerMetre) / 1000.0)));
    }

    /** Arc channel core temperature estimate (K) from current — 5 000 K small arcs to 20 000 K. */
    public static double channelTemperatureK(double amps) {
        return Math.min(20_000, 4_000 + 2_500 * Math.log10(1 + Math.max(0, amps)) * 2);
    }

    /** Spreading resistance (Ω) of a small electrode of radius a in water of conductivity σ. */
    public static double waterSpreadingResistance(double sigma, double radiusM) {
        return 1.0 / (4 * Math.PI * Math.max(1e-6, sigma) * Math.max(1e-4, radiusM));
    }

    /** Resistance between two small electrodes {@code d} apart in water (series spreading, distance term). */
    public static double waterGapResistance(double sigma, double radiusM, double gapM) {
        double r = 2 * waterSpreadingResistance(sigma, radiusM);
        return Math.max(r * 0.05, r - 1.0 / (2 * Math.PI * sigma * Math.max(gapM, radiusM * 2)));
    }

    /** Water conductivity, S/m: fresh or sea, rising ~2%/K with temperature. */
    public static double waterConductivity(boolean salty, double tempC) {
        double base = salty ? WATER_SEA_S_PER_M : WATER_FRESH_S_PER_M;
        return base * (1 + 0.02 * (tempC - 25));
    }

    /** Body resistance (Ω) of a person: dry, wet, or immersed. */
    public static double bodyResistance(boolean wet, boolean immersed) {
        if (immersed) return 300;
        return wet ? 650 : 1500;
    }

    /** Body current (A) for a touch voltage. Skin breaks down above ~500 V (resistance drops to inner). */
    public static double bodyCurrent(double volts, boolean wet, boolean immersed) {
        double v = Math.abs(volts);
        double r = bodyResistance(wet, immersed);
        if (v > 500) r = Math.min(r, 500);
        return v / r;
    }

    /** Minecraft damage (half-hearts) for a body current over a window of {@code seconds}. */
    public static float shockDamage(double amps, double seconds) {
        if (amps < 0.01) return 0;                       // below let-go: tingling only
        if (amps < 0.03) return (float) (1 * seconds * 5); // painful, muscular
        // Fibrillation risk scales with current × time (IEC 60479 c1 curve ~ 50 mA·s).
        double charge = amps * seconds;
        return (float) Math.min(40, 2 + charge / 0.05 * 6 + (amps > 1 ? 4 * Math.log10(amps) * 4 : 0));
    }
}

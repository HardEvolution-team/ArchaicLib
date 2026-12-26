package com.electrifiedded.archaiclib.haev.api.climate;

/**
 * Human thermoregulation — a two-node (core / skin) model in the spirit of Gagge's model, in real
 * seconds and SI units. Pure: no Minecraft types, every input is a plain number.
 *
 * <pre>
 *   C_core·dT_c/dt = M + M_shiver − Q_resp − K·(T_c − T_s)
 *   C_skin·dT_s/dt = K·(T_c − T_s) − Q_dry − E_sk + Q_radiant + Q_solar
 * </pre>
 *
 * <ul>
 *   <li><b>M</b> metabolic heat from activity, plus <b>shivering</b> driven by cold core and skin.</li>
 *   <li><b>K</b> core→skin conductance through blood flow: vasoconstriction when the skin is cold,
 *       vasodilation when the core is warm (Gagge's SKBF law).</li>
 *   <li><b>Q_dry</b> convection + radiation through clothing: {@code (T_s − T_a)·A / (R_cl + 1/(f_cl·h))}.
 *       Wet clothing loses most of its insulation; wind convection grows with √v; in water the
 *       convective coefficient is ~50× that of still air — that is why cold water kills.</li>
 *   <li><b>E_sk</b> sweat evaporation, capped by the vapour-pressure gradient (humid heat cannot be
 *       sweated away; no evaporation under water).</li>
 *   <li><b>Q_resp</b> respiratory losses (breathing cold, dry air).</li>
 *   <li><b>Q_radiant / Q_solar</b> absorbed radiation from fires/lava and the sun.</li>
 * </ul>
 * Integrated with explicit sub-steps sized for stability (the skin node is fast under water).
 */
public final class BodyModel {

    private BodyModel() {}

    /** Mutable body state. */
    public static final class State {
        public double coreC = 36.8;
        public double skinC = 33.7;
        /** Clothing/skin wetness, 0 (dry) .. 1 (soaked). */
        public double wetness = 0;

        public State() {}

        public State(double coreC, double skinC, double wetness) {
            this.coreC = coreC;
            this.skinC = skinC;
            this.wetness = wetness;
        }

        public State copy() { return new State(coreC, skinC, wetness); }
    }

    /** Everything around and on the body for one update. */
    public record Environment(
            double airC,
            double windMs,
            double relativeHumidity,
            boolean submerged,
            boolean inRain,
            double radiantFluxWm2,     // net radiant flux from point sources onto the body, W/m²
            double solarWm2,           // direct solar irradiance on the body, W/m² (0 at night/indoors)
            double activityWatts) {}   // metabolic heat above resting (walking, sprinting, work)

    /** What the person wears. */
    public record Clothing(double clo, double windFactor, double solarFactor) {
        public static final Clothing NONE = new Clothing(0, 1, 1);
    }

    /** Heat flows of the last step (W) and regulation outputs, for symptoms, hunger and HUD. */
    public record Flows(double metabolic, double shivering, double dry, double evaporative,
                        double respiratory, double radiant, double solar, double coreToSkin,
                        double sweatFraction, double shiverFraction) {}

    /**
     * Advance {@code state} by {@code seconds} of real time; returns the flows at the end of the step.
     */
    public static Flows step(State state, Environment env, Clothing cloth, ClimateConfig.Body p,
                             double seconds, int substeps) {
        int n = Math.max(1, substeps);
        double area = p.areaM2;
        double cCore = p.massKg * p.coreFraction * p.specificHeat;
        double cSkin = p.massKg * (1 - p.coreFraction) * p.specificHeat;

        // Wetness dynamics (once per step: slow).
        updateWetness(state, env, p, seconds);

        // Clothing as worn now.
        double clo = Math.max(0, cloth.clo()) * (1 - p.wetInsulationLoss * state.wetness);
        if (env.submerged()) clo *= 0.1;                 // water fills the fabric
        double windEff = env.windMs() * ClimateModel.clamp(cloth.windFactor(), 0, 1)
                + env.windMs() * 0.25 * (1 - ClimateModel.clamp(cloth.windFactor(), 0, 1)); // some still gets through gaps
        double rCl = 0.155 * clo;                        // m²K/W
        double fCl = 1 + 0.15 * clo;
        double hc = env.submerged()
                ? p.waterConvectionH
                : Math.max(3.1, 8.3 * Math.sqrt(Math.max(0, windEff)));
        double hr = env.submerged() ? 0 : p.radiativeH;
        double h = hc + hr;
        double rTotal = rCl + 1.0 / (fCl * h);

        double qRad = env.radiantFluxWm2() * p.projectedAreaM2 * 0.9;
        double qSolar = env.solarWm2() * p.projectedAreaM2 * p.skinAbsorptivity * cloth.solarFactor();
        double baseM = p.restingMetabolism + Math.max(0, env.activityWatts());

        double pa = env.submerged() ? 0 : Atmosphere.vapourPressureKPa(env.airC(), env.relativeHumidity());
        double he = 16.5 * hc;                           // Lewis relation, W/(m²·kPa)
        double reCl = rCl / (16.5 * 0.38);               // clothing evaporative resistance
        double dt = seconds / n;

        double shiver = 0, dry = 0, evap = 0, resp = 0, k = 0, sweatFrac = 0;
        for (int i = 0; i < n; i++) {
            double tc = state.coreC, ts = state.skinC;

            // Shivering.
            double coldCore = Math.max(0, p.setPointCore - tc);
            double coldSkin = Math.max(0, 33.0 - ts);
            // Linear drives plus Gagge's multiplicative core×skin term (19.4 W/(m²·K²)).
            shiver = Math.min(p.maxShivering, p.shiverCoreGain * coldCore + p.shiverSkinGain * coldSkin
                    + 19.4 * coldCore * coldSkin * area);
            double m = baseM + shiver;

            // Skin blood flow (L/(h·m²)) -> conductance.
            double warmSig = Math.max(0, tc - p.setPointCore);
            double coldSig = Math.max(0, p.setPointSkin - ts);
            double skbf = (6.3 + 50.0 * warmSig) / (1 + 0.5 * coldSig);
            skbf = ClimateModel.clamp(skbf, 0.5, 90);
            k = (p.minTissueConductance + 1.163 * skbf) * area;

            // Respiration: sensible + latent.
            resp = env.submerged() ? 0
                    : 0.0014 * m * (34 - env.airC()) + 0.0173 * m * (5.87 - pa);

            // Dry heat loss through clothing + boundary layer.
            dry = (ts - env.airC()) / rTotal * area;

            // Sweating: regulatory demand vs evaporative capacity.
            if (env.submerged()) {
                evap = 0;
                sweatFrac = 0;
            } else {
                double emax = Math.max(0, (Atmosphere.saturationPressureKPa(ts) - pa)
                        / (reCl + 1.0 / (fCl * he))) * area;
                double sw = p.sweatGain * warmSig * Math.exp(Math.max(0, ts - 34) / 10.7); // g/(h·m²)
                double ersw = sw * 0.68 * area;                                           // W
                double ediff = 0.06 * (emax - Math.min(ersw, emax));
                evap = Math.min(emax, ersw + ediff);
                // Water already on the skin (rain, swimming) evaporates first and cools for free.
                evap = Math.min(emax, evap + state.wetness * emax * 0.5);
                sweatFrac = emax > 1e-6 ? ClimateModel.clamp(ersw / Math.max(emax, 1e-6), 0, 1) : (ersw > 0 ? 1 : 0);
            }

            double qcs = k * (tc - ts);
            double dCore = (m - resp - qcs) / cCore;
            double dSkin = (qcs - dry - evap + qRad + qSolar) / cSkin;
            state.coreC = tc + dCore * dt;
            state.skinC = ts + dSkin * dt;
            // The skin cannot get colder than the medium it sits in by conduction alone.
            if (!Double.isFinite(state.coreC)) state.coreC = p.setPointCore;
            if (!Double.isFinite(state.skinC)) state.skinC = 33.7;
        }
        return new Flows(baseM, shiver, dry, evap, resp, qRad, qSolar, k * (state.coreC - state.skinC),
                sweatFrac, p.maxShivering > 0 ? shiver / p.maxShivering : 0);
    }

    private static void updateWetness(State s, Environment env, ClimateConfig.Body p, double seconds) {
        if (env.submerged()) {
            s.wetness = 1;
            return;
        }
        double w = s.wetness;
        if (env.inRain()) w += p.rainWettingRate * seconds;
        // Drying: driven by the vapour-pressure deficit at skin temperature plus wind and radiant heat.
        double deficit = Math.max(0, Atmosphere.saturationPressureKPa(Math.max(env.airC(), s.skinC))
                - Atmosphere.vapourPressureKPa(env.airC(), env.relativeHumidity()));
        double drive = deficit * (1 + 0.3 * env.windMs()) + Math.max(0, env.radiantFluxWm2()) / 1000.0;
        if (!env.inRain()) w -= p.dryingRate * drive * seconds;
        s.wetness = ClimateModel.clamp(w, 0, 1);
    }

    /** Core-temperature stage, coldest to hottest. */
    public enum Stage {
        LETHAL_COLD, SEVERE_HYPOTHERMIA, MODERATE_HYPOTHERMIA, MILD_HYPOTHERMIA, SHIVERING,
        NORMAL, HOT, HEAT_EXHAUSTION, HEAT_STROKE, LETHAL_HEAT;

        public boolean cold() { return ordinal() < NORMAL.ordinal(); }
        public boolean hot() { return ordinal() > NORMAL.ordinal(); }
    }

    public static Stage stageOf(double coreC, ClimateConfig.Body p) {
        if (coreC < p.lethalColdBelow) return Stage.LETHAL_COLD;
        if (coreC < p.severeHypothermiaBelow) return Stage.SEVERE_HYPOTHERMIA;
        if (coreC < p.moderateHypothermiaBelow) return Stage.MODERATE_HYPOTHERMIA;
        if (coreC < p.mildHypothermiaBelow) return Stage.MILD_HYPOTHERMIA;
        if (coreC < p.shiverBelow) return Stage.SHIVERING;
        if (coreC > p.lethalHeatAbove) return Stage.LETHAL_HEAT;
        if (coreC > p.heatStrokeAbove) return Stage.HEAT_STROKE;
        if (coreC > p.heatExhaustionAbove) return Stage.HEAT_EXHAUSTION;
        if (coreC > p.hotAbove) return Stage.HOT;
        return Stage.NORMAL;
    }

    /**
     * The thermal sensation the HUD shows (−3 cold … +3 hot), from the skin and core states plus the
     * heat flow: a person feels the trend before the core moves.
     */
    public static int sensation(State s, Flows f, ClimateConfig.Body p) {
        double skinDev = s.skinC - 33.5;
        double coreDev = s.coreC - p.setPointCore;
        double v = skinDev / 3.0 + coreDev * 2.0;
        if (f != null) v += (f.sweatFraction() - f.shiverFraction()) * 1.0;
        return (int) Math.round(ClimateModel.clamp(v, -3, 3));
    }
}

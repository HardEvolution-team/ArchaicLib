package com.electrifiedded.archaiclib.haev.api.ree.network;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;

/**
 * Pure thermal model of a current-carrying wire segment — no World, no Minecraft types, fully
 * unit-testable. Each segment integrates
 *
 * <pre>   C·dT/dt = P_dissipated − G·(T − T_ambient)</pre>
 *
 * with {@code C = m·c} (segment mass × specific heat) and Newton-cooling conductance
 * {@code G = h · A_surface} over the strand's cylindrical skin. Solved in closed form per step, so
 * the result is exact for any step size and can never overshoot the equilibrium:
 *
 * <pre>   T(t+Δt) = T∞ + (T(t) − T∞)·e^(−Δt/τ),  τ = C/G,  T∞ = T_ambient + P/G</pre>
 *
 * <p>Per-segment state lives in the caller's storage keyed by segment identity (the global-cell key,
 * matching {@code CircuitAssembler#cellKey}); this class is stateless math. Radiative/conductive
 * coupling to other blocks is deliberately out of scope here (that's the block-level heat system).
 */
public final class WireThermal {

    private WireThermal() {}

    /** Default ambient (room) temperature, °C, when no climate is available. */
    public static final double AMBIENT_C = 20.0;

    /** Ambient air at a block position (°C); installed by the climate glue, default constant. */
    public interface Ambient { double at(net.minecraft.world.World world, long blockPos); }

    private static volatile Ambient ambient = (w, p) -> AMBIENT_C;

    public static void setAmbient(Ambient a) { ambient = a == null ? (w, p) -> AMBIENT_C : a; }

    public static double ambientAt(net.minecraft.world.World world, long blockPos) {
        try { return ambient.at(world, blockPos); } catch (RuntimeException e) { return AMBIENT_C; }
    }

    /**
     * Natural-convection coefficient for a thin horizontal strand in still air, W/(m²·K). Higher
     * than the iron-core value (thin wires shed heat well); the main gameplay knob for how much
     * current melts a wire.
     */
    public static final double CONVECTION_H = 15.0;

    /**
     * Staged visual feedback as a segment heats through named thresholds (spec §6.3). Temperatures
     * are absolute °C, tunable; MELTING is not a stage — it is failure (see {@code isMolten}).
     */
    public enum Stage {
        /** Room temperature: no visual change. */
        COOL(0),
        /** Subtle colour shift begins. */
        WARM(100),
        /** Visible dim red glow + minor smoke particles. */
        GLOWING(400),
        /** Bright glow, heat shimmer, audible sizzle. */
        RED_HOT(700);

        /** Onset temperature, °C. */
        public final double onsetC;

        Stage(double onsetC) { this.onsetC = onsetC; }
    }

    /**
     * One integration step for a segment of {@code material} carrying {@code currentA} through
     * {@code ohms}, starting at {@code tempC}. Exact closed-form Newton step.
     *
     * @param segmentLengthM the segment's true length (one pixel step for spool wire)
     */
    public static double nextTemperature(double tempC, double currentA, double ohms,
                                         WireMaterial material, double dtSeconds, double segmentLengthM) {
        double power = currentA * currentA * ohms;
        return step(tempC, power, material, dtSeconds, segmentLengthM);
    }

    /**
     * The exact closed-form step from {@code tempC} under an explicit dissipation of {@code watts}.
     * Public so a caller attributing fractions of an edge's power to shared segments (half each for
     * the two endpoints of one resistor edge) integrates without going through current²·R.
     */
    public static double stepWithPower(double tempC, double watts, WireMaterial material,
                                       double dtSeconds, double segmentLengthM) {
        return step(tempC, watts, material, dtSeconds, segmentLengthM);
    }

    /** The exact closed-form step from {@code tempC} under constant dissipation {@code watts}. */
    private static double step(double tempC, double watts, WireMaterial material,
                               double dtSeconds, double segmentLengthM) {
        return stepWithPower(tempC, watts, material, dtSeconds, segmentLengthM, AMBIENT_C);
    }

    /** Closed-form step against an explicit ambient for a pixel-wide voxel strand (bus-bar skin). */
    public static double stepWithPower(double tempC, double watts, WireMaterial material,
                                       double dtSeconds, double segmentLengthM, double ambientC) {
        return stepWithPower(tempC, watts, material, dtSeconds, segmentLengthM, ambientC, material.geometricDiameterM());
    }

    /**
     * Closed-form step with an explicit cooling diameter: free-angle spans are real round wires, so
     * they shed heat from the skin of their actual metal ({@link WireMaterial#conductorDiameterM()}) —
     * a 1 mm² copper span fuses near the ~80–100 A of Preece's law.
     */
    public static double stepWithPower(double tempC, double watts, WireMaterial material,
                                       double dtSeconds, double segmentLengthM, double ambientC, double diameterM) {
        double capacity = heatCapacityJPerK(material, segmentLengthM);
        // Radiation matters for glowing wire: its exact secant conductance σεA(T²+Ta²)(T+Ta)
        // (ε ≈ 0.6, oxidised metal) joins convection.
        double tk = Math.max(tempC, ambientC) + 273.15, ta = ambientC + 273.15;
        double surface = Math.PI * diameterM * segmentLengthM;
        double conductance = CONVECTION_H * surface
                + 0.6 * 5.670374419e-8 * surface * (tk * tk + ta * ta) * (tk + ta);
        if (capacity <= 0 || conductance <= 0 || dtSeconds <= 0) return tempC;
        double tInf = ambientC + watts / conductance;
        double tau = capacity / conductance;
        return tInf + (tempC - tInf) * Math.exp(-dtSeconds / tau);
    }

    /** Equilibrium temperature (°C) a segment settles at carrying {@code currentA} through {@code ohms}. */
    public static double equilibriumTemperature(double currentA, double ohms,
                                                WireMaterial material, double segmentLengthM) {
        double power = currentA * currentA * ohms;
        double g = coolingConductanceWPerK(material, segmentLengthM);
        return g <= 0 ? Double.POSITIVE_INFINITY : AMBIENT_C + power / g;
    }

    /** Heat capacity of one segment, J/K = mass × specific heat. */
    public static double heatCapacityJPerK(WireMaterial material, double segmentLengthM) {
        return material.massOfSegment(segmentLengthM) * material.specificHeatJPerKgK();
    }

    /** Newton-cooling conductance of one voxel segment, W/K = h × cylindrical skin area (π·d·L). */
    public static double coolingConductanceWPerK(WireMaterial material, double segmentLengthM) {
        double surfaceM2 = Math.PI * material.geometricDiameterM() * segmentLengthM;
        return CONVECTION_H * surfaceM2;
    }

    /** The visual stage for a temperature (highest stage whose threshold is met). */
    public static Stage stageOf(double tempC) {
        if (tempC >= Stage.RED_HOT.onsetC) return Stage.RED_HOT;
        if (tempC >= Stage.GLOWING.onsetC) return Stage.GLOWING;
        if (tempC >= Stage.WARM.onsetC) return Stage.WARM;
        return Stage.COOL;
    }

    /** Whether a segment at {@code tempC} has reached its material's melting point and fails. */
    public static boolean isMolten(double tempC, WireMaterial material) {
        return tempC >= material.meltingPointC();
    }
}

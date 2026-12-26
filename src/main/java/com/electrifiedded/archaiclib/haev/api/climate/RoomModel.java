package com.electrifiedded.archaiclib.haev.api.climate;

/**
 * An enclosed room as <b>one lumped thermal node</b>:
 *
 * <pre>   C·dT/dt = Q_sources − UA·(T − T_out)</pre>
 *
 * <ul>
 *   <li><b>UA</b> (W/K) — the sum over every boundary face of its conductance
 *       {@code A / (1/h_in + d/k + 1/h_out)} (inside film, wall conduction, outside film), plus air
 *       exchange through open faces (doors, gaps). Wool and wood hold heat; stone, glass and metal
 *       leak it.</li>
 *   <li><b>C</b> (J/K) — air ({@code ρ·c_p·V}) plus the thermal mass of the inner wall skin and
 *       furnishings, which is what makes a heated house stay warm for a while after the fire dies.</li>
 *   <li>Solved in closed form: {@code T(t+Δt) = T∞ + (T − T∞)·e^(−Δt/τ)} with {@code T∞ = T_out + Q/UA}
 *       and {@code τ = C/UA} — exact for any step, never overshoots.</li>
 * </ul>
 */
public final class RoomModel {

    /** Air density, kg/m³, and specific heat, J/(kg·K). */
    public static final double AIR_DENSITY = 1.2;
    public static final double AIR_CP = 1005.0;
    /** One block face, m². */
    public static final double FACE_AREA = 1.0;
    /** One block of air, m³. */
    public static final double BLOCK_VOLUME = 1.0;

    private RoomModel() {}

    /** Pure conduction through a slab: {@code k·A·ΔT/d}, W (no surface films). */
    public static double conductionWatts(double k, double areaM2, double thicknessM, double deltaT) {
        return k * areaM2 * deltaT / thicknessM;
    }

    /** Conductance (W/K) of one wall face including both surface films. Infinite h = no film. */
    public static double faceConductance(double k, double thicknessM, double areaM2, double hIn, double hOut) {
        double r = thicknessM / k;
        if (Double.isFinite(hIn) && hIn > 0) r += 1.0 / hIn;
        if (Double.isFinite(hOut) && hOut > 0) r += 1.0 / hOut;
        return areaM2 / r;
    }

    /** Heat capacity (J/K) of {@code volumeBlocks} of air plus {@code wallFaces} of inner skin. */
    public static double heatCapacity(int volumeBlocks, int wallFaces, double wallSkinCapacity) {
        return AIR_DENSITY * AIR_CP * volumeBlocks * BLOCK_VOLUME + wallFaces * wallSkinCapacity;
    }

    /** Steady-state temperature, °C. */
    public static double equilibrium(double outsideC, double sourceWatts, double ua) {
        return ua <= 0 ? Double.POSITIVE_INFINITY : outsideC + sourceWatts / ua;
    }

    /** Time constant τ = C/UA, seconds. */
    public static double timeConstant(double capacity, double ua) {
        return ua <= 0 ? Double.POSITIVE_INFINITY : capacity / ua;
    }

    /** Exact Newton step of a room at {@code tempC} over {@code seconds}. */
    public static double step(double tempC, double outsideC, double sourceWatts, double ua,
                              double capacity, double seconds) {
        if (seconds <= 0 || capacity <= 0) return tempC;
        if (ua <= 1e-9) return tempC + sourceWatts * seconds / capacity; // perfectly insulated
        double tInf = equilibrium(outsideC, sourceWatts, ua);
        return tInf + (tempC - tInf) * Math.exp(-seconds * ua / capacity);
    }

    /** A solved room's thermal description, built by the flood fill. */
    public record Thermal(int volume, int wallFaces, int openFaces, double ua, double capacity,
                          double sourceWatts) {

        public double equilibrium(double outsideC) {
            return RoomModel.equilibrium(outsideC, sourceWatts, ua);
        }

        public double tau() { return timeConstant(capacity, ua); }

        public double step(double tempC, double outsideC, double seconds) {
            return RoomModel.step(tempC, outsideC, sourceWatts, ua, capacity, seconds);
        }
    }
}

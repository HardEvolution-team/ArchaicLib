package com.electrifiedded.archaiclib.haev.api.ree.part;

/**
 * Lumped thermal model of a part's body: {@code C·dT/dt = P − (T − T_amb)/R_th}, integrated in closed
 * form (exact for any step, never overshoots). {@code R_th} is the junction/body-to-ambient thermal
 * resistance (K/W) a datasheet quotes; {@code C_th} the heat capacity (J/K). Temperature is what
 * actually destroys a part — power beyond its rating just gets it there faster.
 */
public final class PartThermal {

    public static final double AMBIENT_C = 20.0;

    private PartThermal() {}

    /** One exact step of {@code dtSeconds} under constant dissipation {@code watts}. */
    public static double step(double tempC, double watts, double rThKPerW, double cThJPerK, double dtSeconds) {
        if (rThKPerW <= 0 || cThJPerK <= 0 || dtSeconds <= 0) return tempC;
        double tInf = AMBIENT_C + Math.max(0, watts) * rThKPerW;
        double tau = rThKPerW * cThJPerK;
        return tInf + (tempC - tInf) * Math.exp(-dtSeconds / tau);
    }

    /** Steady-state temperature at {@code watts}. */
    public static double equilibrium(double watts, double rThKPerW) {
        return AMBIENT_C + Math.max(0, watts) * rThKPerW;
    }
}

package com.electrifiedded.archaiclib.haev.api.thermal;

/**
 * A thing that has a temperature (°C). Attached as a capability to every {@link
 * net.minecraft.item.ItemStack ItemStack} so the simulation can read and drive it, and the tooltip
 * can display it.
 *
 * <p>Carries an <em>unset</em> state: a brand-new stack has no temperature until the simulation
 * first seeds it to its surroundings' ambient. This avoids every freshly-crafted item claiming a
 * bogus 0 °C before it's ever been near the world.
 */
public interface ITemperature {

    /** Current temperature in °C. Meaningless if {@link #isSet()} is false (returns 0). */
    float getCelsius();

    /** Set the temperature in °C (marks it set). */
    void setCelsius(float celsius);

    /** Whether a temperature has been established yet (false on a never-simulated stack). */
    boolean isSet();

    /** True once the item has equilibrated with its surroundings — the sim can skip it until the
     *  surroundings change. Purely an optimization hint; not persisted meaningfully. */
    boolean isSettled();

    void setSettled(boolean settled);
}

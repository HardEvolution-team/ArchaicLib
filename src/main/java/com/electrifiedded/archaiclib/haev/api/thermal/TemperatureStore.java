package com.electrifiedded.archaiclib.haev.api.thermal;

/**
 * Default {@link ITemperature} storage: a live {@code float} °C plus set/settled flags. The live
 * value is exact and updated every simulation step; serialization (see {@link TemperatureCapability})
 * quantizes it to a whole degree so thermally-equilibrated stacks in the same place still share NBT
 * and re-stack in vanilla.
 */
public final class TemperatureStore implements ITemperature {

    private float celsius;
    private boolean set;
    private boolean settled;

    public TemperatureStore() {}

    public TemperatureStore(float celsius) {
        this.celsius = celsius;
        this.set = true;
    }

    @Override public float getCelsius() { return celsius; }

    @Override public void setCelsius(float celsius) {
        this.celsius = celsius;
        this.set = true;
    }

    @Override public boolean isSet() { return set; }

    @Override public boolean isSettled() { return settled; }

    @Override public void setSettled(boolean settled) { this.settled = settled; }
}

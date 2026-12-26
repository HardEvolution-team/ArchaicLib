package com.electrifiedded.archaiclib.haev.api;

/**
 * World dimensions shared by every HaEv module: the build height and the generator's sea level. Code must take them
 * from here (or from {@code WorldHeightConfig}, which is defined by these) instead of assuming vanilla's 256 / 63.
 */
public final class HaEvWorld {
    /** Build height in blocks (cells 0 .. HEIGHT - 1). */
    public static final int HEIGHT = 4096;
    /** The generator's sea level: the sea fills the cells below it, the surface of still sea water is at this y. */
    public static final int SEA_LEVEL = 2048;

    private HaEvWorld() {}
}

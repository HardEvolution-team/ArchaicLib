/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

/** Limits of the rotation network; a mod may set them from its own config before worlds load. */
public final class KineticConfig {
    private KineticConfig() {}
    /** faster parts break */
    public static float maxRpm = 256;
    public static float mediumRpm = 30, fastRpm = 100;
    /** ticks between checks that the source of a part still turns */
    public static int validationTicks = 60;
    public static boolean stress = true;
}

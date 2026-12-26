/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.goggles;

import java.util.List;

/** A tile that tells something to a player who looks at it. Client side; return true if lines were added. */
public interface IGoggleInfo {
    /** only while wearing goggles, see {@link Goggles} */
    default boolean addGoggleLines(List<String> lines, boolean sneaking) { return false; }
    /** always */
    default boolean addHoverLines(List<String> lines, boolean sneaking) { return false; }
}

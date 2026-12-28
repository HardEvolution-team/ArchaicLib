/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

/** Something that will be in the scene when its time has come. */
public final class ElementLink<T extends PonderElement> {
    final Class<T> type;
    public ElementLink(Class<T> type) { this.type = type; }
}

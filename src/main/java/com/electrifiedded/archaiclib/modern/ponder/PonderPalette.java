/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

public enum PonderPalette {
    WHITE(0xeeeeee), BLACK(0x221111), RED(0xff5d6c), GREEN(0x8cba51), BLUE(0x5f6caf), SLOW(0x22ff22), MEDIUM(0x0084ff), FAST(0xff55ff), INPUT(0x7fcde0), OUTPUT(0xddc166);
    public final int color;
    PonderPalette(int c) { color = c; }
}

package com.electrifiedded.archaiclib.haev.api.multiblock.io;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Neutral, format-agnostic result of capturing a structure from the world (requirement §2.1).
 * Both the Java code generator ({@code codegen}) and the JSON writer ({@code io}) render from
 * this single model. Coordinates are already normalized: relative to the controller and
 * de-rotated to the canonical (facing-NORTH) orientation, so the data drops straight into a
 * {@link com.electrifiedded.archaiclib.haev.api.multiblock.Pattern}.
 */
public final class CapturedStructure {

    public enum Type { EXACT, TAG, CAPABILITY, ANY, AIR }

    /** One legend row: what a symbol matches. */
    public static final class Legend {
        public Type type = Type.EXACT;
        public String block;                       // registry name (EXACT)
        public final Map<String, String> properties = new LinkedHashMap<>();
        public String tag;                         // OreDictionary name (TAG)
        public String capability;                  // capability id (CAPABILITY)
    }

    /** A marked IO port at a canonical offset. */
    public static final class PortSpec {
        public final int x, y, z;
        public final String role;
        public PortSpec(int x, int y, int z, String role) {
            this.x = x; this.y = y; this.z = z; this.role = role;
        }
    }

    public int sizeX, sizeY, sizeZ;
    /** Controller position as canonical offset (usually 0,0,0). */
    public int ctrlX, ctrlY, ctrlZ;
    public char controllerSymbol;

    /** aisles[z][row][x]; row 0 is the top (highest Y). */
    public char[][][] aisles;
    public final Map<Character, Legend> legend = new LinkedHashMap<>();
    public final List<PortSpec> ports = new ArrayList<>();
    public final List<String> warnings = new ArrayList<>();

    /** Render aisles as GTCEu-style String[] slices (for codegen / display). */
    public List<String[]> aisleStrings() {
        List<String[]> out = new ArrayList<>();
        for (char[][] slice : aisles) {
            String[] rows = new String[slice.length];
            for (int r = 0; r < slice.length; r++) rows[r] = new String(slice[r]);
            out.add(rows);
        }
        return out;
    }
}

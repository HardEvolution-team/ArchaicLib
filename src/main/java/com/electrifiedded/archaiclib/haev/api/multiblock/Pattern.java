package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

import java.util.Collections;
import java.util.List;

/**
 * An immutable multiblock structure definition.
 *
 * <p>Built from aisles ({@code List<String[]>}: layers by Y, rows by Z, chars by X — same
 * layout as GTCEu, own class namespace) via {@link PatternBuilder}. After construction it
 * is fully immutable and safe to read from any thread with no locking (requirement §3).
 *
 * <p>Internally cells are stored as flat parallel arrays so the validator can iterate the
 * whole structure in O(n) with zero per-cell allocation. Positions are stored <b>relative
 * to the controller cell</b> in a canonical orientation (controller facing {@link
 * EnumFacing#NORTH}); {@link #rotate} maps them onto the controller's actual facing so a
 * single definition serves all four horizontal orientations without duplicated arrays.
 */
public final class Pattern {

    // Symbol table (parallel arrays, indexed by symbol index).
    private final char[] symbols;
    private final IPredicate[] predicates;
    private final PortRole[] portRoles;

    // Flat cell arrays (parallel, indexed by cell index), canonical orientation.
    private final int[] cellX;
    private final int[] cellY;
    private final int[] cellZ;
    private final int[] cellSymbol;

    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final BlockPos controllerOffset; // raw offset of controller inside the aisle box

    Pattern(char[] symbols, IPredicate[] predicates, PortRole[] portRoles,
            int[] cellX, int[] cellY, int[] cellZ, int[] cellSymbol,
            int sizeX, int sizeY, int sizeZ, BlockPos controllerOffset) {
        this.symbols = symbols;
        this.predicates = predicates;
        this.portRoles = portRoles;
        this.cellX = cellX;
        this.cellY = cellY;
        this.cellZ = cellZ;
        this.cellSymbol = cellSymbol;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.controllerOffset = controllerOffset;
    }

    public int cellCount() {
        return cellSymbol.length;
    }

    public int symbolCount() {
        return symbols.length;
    }

    public char symbolAt(int symbolIndex) {
        return symbols[symbolIndex];
    }

    public IPredicate predicateAt(int symbolIndex) {
        return predicates[symbolIndex];
    }

    public PortRole portRoleAt(int symbolIndex) {
        return portRoles[symbolIndex];
    }

    /** Symbol index of cell {@code i} (0..cellCount). */
    public int cellSymbol(int i) {
        return cellSymbol[i];
    }

    /** Canonical (facing NORTH) relative position of cell {@code i}. */
    public BlockPos cellRelPos(int i) {
        return new BlockPos(cellX[i], cellY[i], cellZ[i]);
    }

    /** Raw relative coordinates without allocation — for the hot validation loop. */
    public int relX(int i) { return cellX[i]; }
    public int relY(int i) { return cellY[i]; }
    public int relZ(int i) { return cellZ[i]; }

    public int getSizeX() { return sizeX; }
    public int getSizeY() { return sizeY; }
    public int getSizeZ() { return sizeZ; }

    public BlockPos getControllerOffset() {
        return controllerOffset;
    }

    /**
     * Rotate a canonical relative offset onto {@code facing} (horizontal only; Y unchanged).
     * Canonical facing is NORTH (identity). This is a pure function used both by the
     * validator (to place cells in the world) and by the "test" tool.
     */
    public static void rotate(int x, int z, EnumFacing facing, int[] out) {
        switch (facing) {
            case NORTH: out[0] = x;  out[1] = z;  break; // identity
            case EAST:  out[0] = -z; out[1] = x;  break; // 90° CW
            case SOUTH: out[0] = -x; out[1] = -z; break; // 180°
            case WEST:  out[0] = z;  out[1] = -x; break; // 270° CW
            default:    out[0] = x;  out[1] = z;  break; // non-horizontal: no rotation
        }
    }

    /** Absolute world position of cell {@code i} given the controller pos and facing. */
    public BlockPos worldPos(int i, BlockPos controllerPos, EnumFacing facing, int[] scratch2) {
        rotate(cellX[i], cellZ[i], facing, scratch2);
        return controllerPos.add(scratch2[0], cellY[i], scratch2[1]);
    }

    public List<Character> uniqueSymbols() {
        Character[] boxed = new Character[symbols.length];
        for (int i = 0; i < symbols.length; i++) boxed[i] = symbols[i];
        return Collections.unmodifiableList(java.util.Arrays.asList(boxed));
    }
}

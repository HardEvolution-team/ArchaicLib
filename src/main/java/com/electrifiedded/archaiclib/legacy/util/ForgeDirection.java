package com.electrifiedded.archaiclib.legacy.util;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/**
 * 1.7.10 {@code net.minecraftforge.common.util.ForgeDirection}, same ordinals as {@link EnumFacing}
 * (DOWN, UP, NORTH, SOUTH, WEST, EAST, UNKNOWN), plus conversions to and from 1.12 types.
 */
public enum ForgeDirection {
    DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1), WEST(-1, 0, 0), EAST(1, 0, 0), UNKNOWN(0, 0, 0);

    public final int offsetX, offsetY, offsetZ;
    public final int flag;
    public static final ForgeDirection[] VALID_DIRECTIONS = { DOWN, UP, NORTH, SOUTH, WEST, EAST };
    public static final int[] OPPOSITES = { 1, 0, 3, 2, 5, 4, 6 };
    /** rotation tables of 1.7 (index [axis][dir]) */
    public static final int[][] ROTATION_MATRIX = {
            { 0, 1, 4, 5, 3, 2, 6 }, { 0, 1, 5, 4, 2, 3, 6 }, { 5, 4, 2, 3, 0, 1, 6 },
            { 4, 5, 2, 3, 1, 0, 6 }, { 2, 3, 1, 0, 4, 5, 6 }, { 3, 2, 0, 1, 4, 5, 6 }, { 0, 1, 2, 3, 4, 5, 6 } };

    ForgeDirection(int x, int y, int z) {
        offsetX = x; offsetY = y; offsetZ = z;
        flag = 1 << ordinal();
    }

    public static ForgeDirection getOrientation(int id) {
        return id >= 0 && id < VALID_DIRECTIONS.length ? VALID_DIRECTIONS[id] : UNKNOWN;
    }

    public static ForgeDirection from(EnumFacing f) { return f == null ? UNKNOWN : VALID_DIRECTIONS[f.ordinal()]; }

    public EnumFacing toFacing() { return this == UNKNOWN ? null : EnumFacing.byIndex(ordinal()); }

    public ForgeDirection getOpposite() { return getOrientation(OPPOSITES[ordinal()]); }

    public ForgeDirection getRotation(ForgeDirection axis) { return getOrientation(ROTATION_MATRIX[axis.ordinal()][ordinal()]); }

    public BlockPos offset(BlockPos p) { return p.add(offsetX, offsetY, offsetZ); }
    public BlockPos offset(BlockPos p, int n) { return p.add(offsetX * n, offsetY * n, offsetZ * n); }
}

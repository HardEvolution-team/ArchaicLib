package com.electrifiedded.archaiclib.legacy.util;

/**
 * 1.7.10 {@code net.minecraft.util.Direction}: the horizontal 0..3 direction tables (0 south, 1 west, 2 north,
 * 3 east) used by beds, cocoa, vines, trees and many mods.
 */
public final class LegacyDirection {
    public static final int[] offsetX = { 0, -1, 0, 1 };
    public static final int[] offsetZ = { 1, 0, -1, 0 };
    public static final String[] directions = { "SOUTH", "WEST", "NORTH", "EAST" };
    /** direction -> 1.7 facing (side) index. */
    public static final int[] directionToFacing = { 3, 4, 2, 5 };
    /** 1.7 facing (side) index -> direction, -1 for up/down. */
    public static final int[] facingToDirection = { -1, -1, 2, 0, 1, 3 };
    public static final int[] rotateOpposite = { 2, 3, 0, 1 };
    public static final int[] rotateRight = { 1, 2, 3, 0 };
    public static final int[] rotateLeft = { 3, 0, 1, 2 };
    public static final int[][] bedDirection = { { 1, 0, 3, 2, 5, 4 }, { 1, 0, 5, 4, 2, 3 }, { 1, 0, 2, 3, 4, 5 }, { 1, 0, 4, 5, 3, 2 } };

    private LegacyDirection() {}

    /** 1.7 {@code Direction.getMovementDirection(dx, dz)}. */
    public static int getMovementDirection(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0.0D ? 1 : 3) : (dz > 0.0D ? 2 : 0);
    }
}

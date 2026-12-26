package com.electrifiedded.archaiclib.haev.api.ree.part;

import net.minecraft.util.EnumFacing;

/**
 * Pure integer/continuous geometry of a part mounted on a surface. A part is authored in a LOCAL
 * pixel frame: {@code x} runs along {@code right} (the part's length), {@code y} along {@code up}
 * (across it, in the surface plane), {@code z} along {@code outward} (away from the surface it sits
 * on). Local cell {@code (i,j,k)} spans {@code [i,i+1]×[j,j+1]×[k,k+1]} in local pixel space.
 *
 * <p>{@code up = outward × right}, so every orientation is a proper rotation — a model looks the same
 * on a floor, a wall or a ceiling, just turned.
 */
public final class PartGeometry {

    private PartGeometry() {}

    public static boolean valid(EnumFacing right, EnumFacing outward) {
        return right != null && outward != null && right.getAxis() != outward.getAxis();
    }

    public static EnumFacing up(EnumFacing right, EnumFacing outward) {
        int x = outward.getYOffset() * right.getZOffset() - outward.getZOffset() * right.getYOffset();
        int y = outward.getZOffset() * right.getXOffset() - outward.getXOffset() * right.getZOffset();
        int z = outward.getXOffset() * right.getYOffset() - outward.getYOffset() * right.getXOffset();
        return EnumFacing.getFacingFromVector(x, y, z);
    }

    /** Integer offset of local cell {@code local} from the origin cell, in global pixels. */
    public static int[] cellOffset(EnumFacing right, EnumFacing outward, int[] local) {
        EnumFacing up = up(right, outward);
        return new int[]{
                right.getXOffset() * local[0] + up.getXOffset() * local[1] + outward.getXOffset() * local[2],
                right.getYOffset() * local[0] + up.getYOffset() * local[1] + outward.getYOffset() * local[2],
                right.getZOffset() * local[0] + up.getZOffset() * local[1] + outward.getZOffset() * local[2]
        };
    }

    /**
     * A continuous local pixel point to a global pixel point, for rendering/picking. Rotation is
     * about the ORIGIN CELL'S CENTRE, so local cell 0 maps onto the origin cell for every
     * orientation (including the negative-axis ones).
     */
    public static double[] point(EnumFacing right, EnumFacing outward, int ogx, int ogy, int ogz,
                                 double lx, double ly, double lz) {
        EnumFacing up = up(right, outward);
        double x = lx - 0.5, y = ly - 0.5, z = lz - 0.5;
        return new double[]{
                ogx + 0.5 + right.getXOffset() * x + up.getXOffset() * y + outward.getXOffset() * z,
                ogy + 0.5 + right.getYOffset() * x + up.getYOffset() * y + outward.getYOffset() * z,
                ogz + 0.5 + right.getZOffset() * x + up.getZOffset() * y + outward.getZOffset() * z
        };
    }

    /**
     * The orientation a part gets when placed on a face with {@code outward} normal. {@code
     * playerFacing} is the player's horizontal look; {@code alternate} (sneak) turns the part 90°.
     * Floors/ceilings run left→right across the view; walls run horizontally along the wall.
     */
    public static EnumFacing placementRight(EnumFacing outward, EnumFacing playerFacing, boolean alternate) {
        EnumFacing right;
        if (outward.getAxis() == EnumFacing.Axis.Y) {
            right = alternate ? playerFacing : playerFacing.rotateY();
        } else {
            right = alternate ? EnumFacing.UP : outward.rotateYCCW();
        }
        if (right.getAxis() == outward.getAxis()) {
            for (EnumFacing f : EnumFacing.VALUES) if (f.getAxis() != outward.getAxis()) return f;
        }
        return right;
    }
}

package com.electrifiedded.archaiclib.modern.sublevel;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** What of a block the physics can touch. */
final class Shapes {
    private Shapes() {}

    /** a full cube, held as one voxel */
    static final double[] CUBE = new double[0];

    /** the middle of the box around all boxes, inside the block */
    static double[] middle(double[] shape) {
        if (shape == null || shape == CUBE) return new double[]{.5, .5, .5};
        double[] out = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            double min = 1, max = 0;
            for (int i = 0; i < shape.length; i += 6) { min = Math.min(min, shape[i + axis]); max = Math.max(max, shape[i + 3 + axis]); }
            out[axis] = (Math.max(0, min) + Math.min(1, max)) / 2;
        }
        return out;
    }

    /** null: nothing to touch; {@link #CUBE}; or six numbers a box, from the corner of the block */
    static double[] of(World world, BlockPos pos, IBlockState state) {
        if (state.getBlock().isAir(state, world, pos) || state.getMaterial().isLiquid()) return null;
        List<AxisAlignedBB> boxes = new ArrayList<>();
        state.addCollisionBoxToList(world, pos, new AxisAlignedBB(pos).grow(1), boxes, null, false);
        if (boxes.isEmpty()) return null;
        AxisAlignedBB first = boxes.get(0);
        if (boxes.size() == 1 && first.minX <= pos.getX() && first.minY <= pos.getY() && first.minZ <= pos.getZ()
                && first.maxX >= pos.getX() + 1 && first.maxY == pos.getY() + 1 && first.maxZ >= pos.getZ() + 1) return CUBE;
        double[] out = new double[boxes.size() * 6];
        int i = 0;
        for (AxisAlignedBB b : boxes) {
            out[i++] = b.minX - pos.getX(); out[i++] = b.minY - pos.getY(); out[i++] = b.minZ - pos.getZ();
            out[i++] = b.maxX - pos.getX(); out[i++] = b.maxY - pos.getY(); out[i++] = b.maxZ - pos.getZ();
        }
        return out;
    }
}

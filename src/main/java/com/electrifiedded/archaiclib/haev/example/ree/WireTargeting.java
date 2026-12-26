package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * Makes wire <b>tangible</b>. Free-wire voxels are data, not blocks — the vanilla ray trace flies
 * straight through them, which is why tools kept "ignoring" laid wire. This picker walks the eye
 * ray through the pixel lattice and returns the nearest wire-store voxel under the crosshair
 * (copper AND iron cores), with the exact hit vector and entry face.
 *
 * <p>Every REE tool targets through this instead of the vanilla block hit, so clicking ON a strand
 * selects THE STRAND — enabling pull-from-wire, splices onto existing runs, and precise anchors.
 */
public final class WireTargeting {

    /** A picked wire-store voxel: block pos, local cell, entry face, exact hit point. */
    public record Hit(BlockPos pos, int x, int y, int z, EnumFacing face, Vec3d hitVec, WireVoxel voxel) {

        /** Global pixel cell of the hit voxel. */
        public int[] globalCell() {
            return new int[]{pos.getX() * 16 + x, pos.getY() * 16 + y, pos.getZ() * 16 + z};
        }
    }

    private static final double PX = 1.0 / 16.0;
    /** Sampling step along the eye ray — half a pixel so no voxel can be skipped. */
    private static final double STEP = PX / 2;

    private WireTargeting() {}

    /**
     * The nearest wire-store voxel intersected by the player's look ray within {@code reach} blocks,
     * or null. Includes iron core pixels (they are tangible parts of the build too).
     */
    @Nullable
    public static Hit pick(World world, EntityPlayer player, double reach) {
        Vec3d start = player.getPositionEyes(1.0F);
        Vec3d end = start.add(player.getLookVec().scale(reach));

        Hit best = null;
        double bestSq = Double.MAX_VALUE;
        Set<Long> tested = new HashSet<>();

        int samples = (int) Math.ceil(start.distanceTo(end) / STEP);
        for (int i = 0; i <= samples; i++) {
            Vec3d p = start.add(end.subtract(start).scale((double) i / samples));
            BlockPos bp = new BlockPos(p);
            long key = bp.toLong();
            if (!tested.add(key)) continue;
            for (WireVoxel v : storeAt(world, bp)) {
                AxisAlignedBB box = voxelBox(bp, v);
                RayTraceResult rt = box.calculateIntercept(start, end);
                if (rt == null) continue;
                double d = rt.hitVec.squareDistanceTo(start);
                if (d < bestSq) {
                    bestSq = d;
                    best = new Hit(bp, v.x(), v.y(), v.z(), rt.sideHit, rt.hitVec, v);
                }
            }
        }
        return best;
    }

    /** Distance from the eyes to a picked wire hit, squared — for comparing against the block hit. */
    public static double distanceSqFrom(EntityPlayer player, Hit hit) {
        return hit.hitVec().squareDistanceTo(player.getPositionEyes(1.0F));
    }

    private static Iterable<WireVoxel> storeAt(World world, BlockPos bp) {
        // Combined view: player-laid store pixels PLUS device-tile sockets — sockets are tangible
        // targets exactly like laid wire.
        return com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager.INSTANCE.voxelsAt(world, bp);
    }

    private static AxisAlignedBB voxelBox(BlockPos bp, WireVoxel v) {
        return new AxisAlignedBB(
                bp.getX() + v.x() * PX, bp.getY() + v.y() * PX, bp.getZ() + v.z() * PX,
                bp.getX() + (v.x() + 1) * PX, bp.getY() + (v.y() + 1) * PX,
                bp.getZ() + (v.z() + 1) * PX);
    }
}

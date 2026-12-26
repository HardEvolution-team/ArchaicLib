package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;

/** Turns a box made for "up" to other sides or axes. */
public final class ModernShapes {
    private ModernShapes() {}

    public static AxisAlignedBB towards(AxisAlignedBB b, EnumFacing f) {
        switch (f) {
            case DOWN: return new AxisAlignedBB(b.minX, 1 - b.maxY, b.minZ, b.maxX, 1 - b.minY, b.maxZ);
            case SOUTH: return new AxisAlignedBB(b.minX, b.minZ, b.minY, b.maxX, b.maxZ, b.maxY);
            case NORTH: return new AxisAlignedBB(b.minX, b.minZ, 1 - b.maxY, b.maxX, b.maxZ, 1 - b.minY);
            case EAST: return new AxisAlignedBB(b.minY, b.minX, b.minZ, b.maxY, b.maxX, b.maxZ);
            case WEST: return new AxisAlignedBB(1 - b.maxY, b.minX, b.minZ, 1 - b.minY, b.maxX, b.maxZ);
            default: return b;
        }
    }

    /** turns a box made for south around the vertical */
    public static AxisAlignedBB fromSouth(AxisAlignedBB b, EnumFacing f) {
        switch (f) {
            case NORTH: return new AxisAlignedBB(1 - b.maxX, b.minY, 1 - b.maxZ, 1 - b.minX, b.maxY, 1 - b.minZ);
            case EAST: return new AxisAlignedBB(b.minZ, b.minY, 1 - b.maxX, b.maxZ, b.maxY, 1 - b.minX);
            case WEST: return new AxisAlignedBB(1 - b.maxZ, b.minY, b.minX, 1 - b.minZ, b.maxY, b.maxX);
            default: return b;
        }
    }

    /** the same for a box made for north */
    public static AxisAlignedBB fromNorth(AxisAlignedBB b, EnumFacing f) { return fromSouth(b, f.getOpposite()); }

    public static AxisAlignedBB union(Iterable<AxisAlignedBB> l) {
        AxisAlignedBB r = null;
        for (AxisAlignedBB b : l) r = r == null ? b : r.union(b);
        return r;
    }

    /** for {@link net.minecraft.block.Block#collisionRayTrace} of a block made of several boxes: the nearest hit */
    @javax.annotation.Nullable
    public static RayTraceResult trace(BlockPos pos, Vec3d from, Vec3d to, Iterable<AxisAlignedBB> boxes) {
        RayTraceResult best = null;
        for (AxisAlignedBB b : boxes) {
            RayTraceResult r = b.offset(pos).calculateIntercept(from, to);
            if (r != null && (best == null || r.hitVec.squareDistanceTo(from) < best.hitVec.squareDistanceTo(from))) best = r;
        }
        return best == null ? null : new RayTraceResult(best.hitVec, best.sideHit, pos);
    }

    public static AxisAlignedBB along(AxisAlignedBB b, EnumFacing.Axis a) {
        return towards(b, EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE, a));
    }
}

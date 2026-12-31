package com.electrifiedded.archaiclib.modern.sublevel;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A structure of blocks that moves on its own. The blocks are ordinary blocks of the same world inside a plot
 * ({@link PlotGrid}), tiles and all; the pose says where they appear.
 */
public final class SubLevel {
    static final class Block {
        IBlockState state;
        double[] shape;
        double mass, friction, restitution;
        /** where its weight sits, from the corner of the block: the middle of what can be touched */
        double mx = .5, my = .5, mz = .5;
    }

    public final UUID id;
    final int plot, body;
    /** the blocks of the plot, in the order they came */
    final Map<BlockPos, Block> blocks = new LinkedHashMap<>();
    final MassTracker mass = new MassTracker();
    /** the centre of mass in plot coordinates, and where it is in the world */
    double cx, cy, cz, x, y, z, qx, qy, qz, qw = 1, vx, vy, vz, wx, wy, wz;
    boolean shapesDirty = true, checkSplit, sleeping, inPhysics;

    SubLevel(UUID id, int plot, int body) {
        this.id = id;
        this.plot = plot;
        this.body = body;
        BlockPos c = PlotGrid.centre(plot);
        cx = c.getX(); cy = c.getY(); cz = c.getZ();
    }

    public int blockCount() { return blocks.size(); }
    public double mass() { return mass.mass(); }
    public Vec3d centreOfMass() { return new Vec3d(cx, cy, cz); }
    public Vec3d position() { return new Vec3d(x, y, z); }
    /** blocks per second */
    public Vec3d velocity() { return new Vec3d(vx, vy, vz); }
    /** radians per second */
    public Vec3d angularVelocity() { return new Vec3d(wx, wy, wz); }
    public double[] orientation() { return new double[]{qx, qy, qz, qw}; }
    public boolean isSleeping() { return sleeping; }

    /** a direction of the plot as it points in the world */
    public Vec3d rotate(Vec3d v) {
        double tx = 2 * (qy * v.z - qz * v.y), ty = 2 * (qz * v.x - qx * v.z), tz = 2 * (qx * v.y - qy * v.x);
        return new Vec3d(v.x + qw * tx + qy * tz - qz * ty, v.y + qw * ty + qz * tx - qx * tz, v.z + qw * tz + qx * ty - qy * tx);
    }

    public Vec3d toWorld(Vec3d inPlot) { return rotate(inPlot.subtract(cx, cy, cz)).add(x, y, z); }

    public Vec3d toPlot(Vec3d inWorld) {
        Vec3d v = inWorld.subtract(x, y, z);
        double tx = 2 * (-qy * v.z + qz * v.y), ty = 2 * (-qz * v.x + qx * v.z), tz = 2 * (-qx * v.y + qy * v.x);
        return new Vec3d(v.x + qw * tx - qy * tz + qz * ty + cx, v.y + qw * ty - qz * tx + qx * tz + cy, v.z + qw * tz - qx * ty + qy * tx + cz);
    }

    double[] pose() { return new double[]{x, y, z, qx, qy, qz, qw}; }

    /** plot box around the blocks: minimum and maximum corner */
    double[] bounds() {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (BlockPos p : blocks.keySet()) {
            b[0] = Math.min(b[0], p.getX()); b[1] = Math.min(b[1], p.getY()); b[2] = Math.min(b[2], p.getZ());
            b[3] = Math.max(b[3], p.getX() + 1); b[4] = Math.max(b[4], p.getY() + 1); b[5] = Math.max(b[5], p.getZ() + 1);
        }
        return b;
    }
}

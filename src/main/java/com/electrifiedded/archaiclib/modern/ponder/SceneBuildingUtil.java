/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;

/** Points and blocks of a scene. */
public final class SceneBuildingUtil {
    private final BlockPos size;
    private final Select select = new Select();
    private final Vectors vector = new Vectors();
    private final Grid grid = new Grid();
    SceneBuildingUtil(BlockPos size) { this.size = size; }
    public Select select() { return select; }
    public Vectors vector() { return vector; }
    public Grid grid() { return grid; }

    public final class Grid {
        public BlockPos at(int x, int y, int z) { return new BlockPos(x, y, z); }
        public BlockPos zero() { return BlockPos.ORIGIN; }
    }
    public final class Vectors {
        public Vec3d centerOf(int x, int y, int z) { return new Vec3d(x + .5, y + .5, z + .5); }
        public Vec3d centerOf(BlockPos p) { return centerOf(p.getX(), p.getY(), p.getZ()); }
        public Vec3d topOf(int x, int y, int z) { return new Vec3d(x + .5, y + 1, z + .5); }
        public Vec3d topOf(BlockPos p) { return topOf(p.getX(), p.getY(), p.getZ()); }
        public Vec3d blockSurface(BlockPos p, EnumFacing f) { return blockSurface(p, f, 0); }
        public Vec3d blockSurface(BlockPos p, EnumFacing f, float margin) { return centerOf(p).add(new Vec3d(f.getDirectionVec()).scale(.5 + margin)); }
        public Vec3d of(double x, double y, double z) { return new Vec3d(x, y, z); }
    }
    public final class Select {
        public Selection everywhere() { return fromTo(BlockPos.ORIGIN, size.add(-1, -1, -1)); }
        public Selection position(int x, int y, int z) { return position(new BlockPos(x, y, z)); }
        public Selection position(BlockPos p) { return new Selection(p, p); }
        public Selection fromTo(int x, int y, int z, int X, int Y, int Z) { return new Selection(new BlockPos(x, y, z), new BlockPos(X, Y, Z)); }
        public Selection fromTo(BlockPos a, BlockPos b) { return new Selection(a, b); }
        public Selection column(int x, int z) { return new Selection(new BlockPos(x, 1, z), new BlockPos(x, 1 + size.getY(), z)); }
        public Selection layer(int y) { return layers(y, 1); }
        public Selection layersFrom(int y) { return layers(y, size.getY() - y); }
        public Selection layers(int y, int h) { return new Selection(new BlockPos(0, y, 0), new BlockPos(size.getX() - 1, y + Math.min(size.getY() - y, h) - 1, size.getZ() - 1)); }
        public Selection cuboid(BlockPos p, Vec3i s) { return new Selection(p, p.add(s)); }
    }
}

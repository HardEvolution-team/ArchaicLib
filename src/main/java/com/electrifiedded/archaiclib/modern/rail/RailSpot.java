/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.rail;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** The end of a rail, to half a block; there two rails meet. */
public class RailSpot {
    public final int x, y, z, dim;
    /** sixteenths higher */
    public final int lift;
    public RailSpot(Vec3d v, int dim) { this(v, dim, 0); }
    public RailSpot(Vec3d v, int dim, int lift) { this((int) Math.round(v.x * 2), MathHelper.floor(v.y * 2 + 1e-6), (int) Math.round(v.z * 2), dim, lift); }
    private RailSpot(int x, int y, int z, int dim, int lift) { this.x = x; this.y = y; this.z = z; this.dim = dim; this.lift = lift; }
    public Vec3d at() { return new Vec3d(x / 2., y / 2. + lift / 16., z / 2.); }
    @Override public boolean equals(Object o) { return o instanceof RailSpot && ((RailSpot) o).dim == dim && sameIn((RailSpot) o); }
    /** in any dimension */
    public boolean sameIn(RailSpot s) { return s.x == x && s.y == y && s.z == z && s.lift == lift; }
    @Override public int hashCode() { return (y + ((z + lift * 31) * 31 + dim) * 31) * 31 + x; }
    @Override public String toString() { return "RailSpot" + at() + "@" + dim; }
    public NBTTagCompound write() { NBTTagCompound t = new NBTTagCompound(); t.setIntArray("Spot", new int[]{x, y, z, dim, lift}); return t; }
    public static RailSpot read(NBTTagCompound t) { int[] a = t.getIntArray("Spot"); return a.length < 5 ? new RailSpot(0, 0, 0, 0, 0) : new RailSpot(a[0], a[1], a[2], a[3], a[4]); }
    /** blocks that touch it */
    public Set<BlockPos> around() {
        Set<BlockPos> r = new LinkedHashSet<>();
        for (int i = 0; i < 8; i++) r.add(new BlockPos(x / 2. + ((i & 1) == 0 ? .125 : -.125), y / 2. + ((i & 2) == 0 ? .125 : -.125), z / 2. + ((i & 4) == 0 ? .125 : -.125)));
        return r;
    }

    /** the same, found on the way along rails */
    public static final class Found extends RailSpot {
        @Nullable public final Curve curve;
        final boolean forced;
        final Vec3d direction, normal;
        Found(Vec3d v, int dim, int lift, @Nullable Curve c, boolean forced, @Nullable Vec3d direction, Vec3d normal) { super(v, dim, lift); curve = c; this.forced = forced || c != null; this.direction = direction == null ? null : direction.normalize(); this.normal = normal; }
        boolean bends(Vec3d d) { return direction != null && Math.abs(d.dotProduct(direction)) < 7 / 8.; }
    }
}

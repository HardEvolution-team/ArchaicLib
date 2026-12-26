/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.block.*;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.EnumFacing.AxisDirection;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** Where the blocks of a contraption go when it comes to rest: a turn by quarters around one axis and an offset. */
public final class Placing {
    /** Blocks that turn in their own way around any axis. */
    public interface Turner { IBlockState turned(IBlockState s, Placing p); }
    private static final Map<Block, Turner> TURNERS = new HashMap<>();
    public static void turner(Block b, Turner t) { TURNERS.put(b, t); }

    public final BlockPos offset;
    @Nullable public final Axis axis;
    /** quarter turns, 0..3, counterclockwise as seen from the positive end of the axis */
    public final int quarters;
    private final Rot rot;

    public Placing(BlockPos offset, @Nullable Axis axis, double degrees) {
        this.offset = offset;
        int q = axis == null ? 0 : Math.floorMod((int) Math.round(degrees / 90), 4);
        this.axis = q == 0 ? null : axis;
        quarters = q;
        rot = Rot.of(this.axis, q * 90);
    }

    /** something seen from the middle of a block */
    public BlockPos way(BlockPos v) { Vec3d r = rot.turn(new Vec3d(v)); return new BlockPos(Math.round(r.x), Math.round(r.y), Math.round(r.z)); }
    public Vec3d apply(Vec3d local) { return rot.turn(local.subtract(.5, .5, .5)).add(offset.getX() + .5, offset.getY() + .5, offset.getZ() + .5); }
    public BlockPos apply(BlockPos local) { return axis == null ? local.add(offset) : new BlockPos(apply(new Vec3d(local.getX() + .5, local.getY() + .5, local.getZ() + .5))); }
    public BlockPos unapply(BlockPos p) {
        Vec3d v = rot.back(new Vec3d(p.getX() - offset.getX(), p.getY() - offset.getY(), p.getZ() - offset.getZ()));
        return new BlockPos(Math.round(v.x), Math.round(v.y), Math.round(v.z));
    }
    public boolean tilts() { return axis != null && axis != Axis.Y; }

    public EnumFacing turn(EnumFacing f) {
        if (axis == null || f.getAxis() == axis) return f;
        Vec3d v = rot.turn(new Vec3d(f.getDirectionVec()));
        return EnumFacing.getFacingFromVector((float) v.x, (float) v.y, (float) v.z);
    }
    public Axis turn(Axis a) { return turn(EnumFacing.getFacingFromAxis(AxisDirection.POSITIVE, a)).getAxis(); }
    /** around the vertical */
    public Rotation rotation() { return quarters == 0 ? Rotation.NONE : quarters == 1 ? Rotation.COUNTERCLOCKWISE_90 : quarters == 2 ? Rotation.CLOCKWISE_180 : Rotation.CLOCKWISE_90; }

    /** 1.12 turns states only around the vertical; the other axes are done by the names of the properties */
    @SuppressWarnings("unchecked")
    public IBlockState apply(IBlockState s) {
        if (axis == null) return s;
        Block b = s.getBlock();
        Turner t = TURNERS.get(b);
        if (t == null && b instanceof Turner) t = (Turner) b;
        if (t != null) return t.turned(s, this);
        if (axis == Axis.Y) return s.withRotation(rotation());
        if (b instanceof BlockStairs) return stairs(s);
        if (b instanceof BlockLog && s.getPropertyKeys().contains(BlockLog.LOG_AXIS)) {
            BlockLog.EnumAxis a = s.getValue(BlockLog.LOG_AXIS);
            return a == BlockLog.EnumAxis.NONE ? s : s.withProperty(BlockLog.LOG_AXIS, BlockLog.EnumAxis.fromFacingAxis(turn(Axis.valueOf(a.name()))));
        }
        if (b instanceof BlockSlab && quarters == 2 && !((BlockSlab) b).isDouble() && s.getPropertyKeys().contains(BlockSlab.HALF)) return s.cycleProperty(BlockSlab.HALF);
        for (IProperty<?> p : s.getPropertyKeys()) {
            if (p.getName().equals("facing") && p.getValueClass() == EnumFacing.class) {
                IProperty<EnumFacing> f = (IProperty<EnumFacing>) p;
                EnumFacing to = turn(s.getValue(f));
                IBlockState r = f.getAllowedValues().contains(to) ? s.withProperty(f, to) : s;
                return along(s, r, to);
            }
            if (p.getName().equals("axis") && p.getValueClass() == Axis.class) {
                IProperty<Axis> a = (IProperty<Axis>) p;
                Axis to = turn(s.getValue(a));
                return a.getAllowedValues().contains(to) ? s.withProperty(a, to) : s;
            }
        }
        return s;
    }

    /** facing and a shaft along one of the two axes across it */
    private IBlockState along(IBlockState from, IBlockState to, EnumFacing facing) {
        if (!(from.getBlock() instanceof com.electrifiedded.archaiclib.modern.kinetics.BlockKineticDual)) return to;
        Axis want = turn(((com.electrifiedded.archaiclib.modern.kinetics.BlockKineticDual) from.getBlock()).rotorAxis(from));
        IBlockState other = to.cycleProperty(com.electrifiedded.archaiclib.modern.block.ModernProps.ALONG_FIRST);
        return ((com.electrifiedded.archaiclib.modern.kinetics.BlockKineticDual) to.getBlock()).rotorAxis(to) == want ? to : other;
    }

    private IBlockState stairs(IBlockState s) {
        EnumFacing f = s.getValue(BlockStairs.FACING);
        boolean top = s.getValue(BlockStairs.HALF) == BlockStairs.EnumHalf.TOP;
        if (f.getAxis() == axis) return quarters == 2 ? s.cycleProperty(BlockStairs.HALF) : s;
        // the two full sides are "facing" and below (or above): they stay full
        EnumFacing x = turn(f), y = turn(top ? EnumFacing.UP : EnumFacing.DOWN);
        EnumFacing level = x.getAxis().isHorizontal() ? x : y, up = level == x ? y : x;
        return s.withProperty(BlockStairs.FACING, level).withProperty(BlockStairs.HALF, up == EnumFacing.UP ? BlockStairs.EnumHalf.TOP : BlockStairs.EnumHalf.BOTTOM);
    }
}

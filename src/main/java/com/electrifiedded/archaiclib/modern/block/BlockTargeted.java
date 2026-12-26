/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.block;

import com.electrifiedded.archaiclib.modern.block.ModernProps.AttachFace;
import com.electrifiedded.archaiclib.modern.value.ValueBoxes;
import com.electrifiedded.archaiclib.modern.wrench.IWrenchable;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/** Works on the block at one of its six sides: "target" floor or ceiling, or else the side "facing", which then only turns the picture. */
public class BlockTargeted extends ModernBlock implements IWrenchable {
    public BlockTargeted(ModernSpec s, IProperty<?>... more) { super(s, join(more)); setDefaultState(getDefaultState().withProperty(ModernProps.TARGET, AttachFace.WALL)); }
    private static IProperty<?>[] join(IProperty<?>[] more) {
        IProperty<?>[] l = new IProperty<?>[more.length + 2];
        l[0] = ModernProps.TARGET;
        l[1] = ModernProps.FACING4;
        System.arraycopy(more, 0, l, 2, more.length);
        return l;
    }

    public static EnumFacing target(IBlockState s) {
        AttachFace a = s.getValue(ModernProps.TARGET);
        return a == AttachFace.CEILING ? EnumFacing.UP : a == AttachFace.FLOOR ? EnumFacing.DOWN : s.getValue(ModernProps.FACING4);
    }
    private static IBlockState towards(IBlockState s, EnumFacing f, EnumFacing level) {
        return s.withProperty(ModernProps.TARGET, f == EnumFacing.UP ? AttachFace.CEILING : f == EnumFacing.DOWN ? AttachFace.FLOOR : AttachFace.WALL).withProperty(ModernProps.FACING4, f.getAxis().isVertical() ? level : f);
    }

    /** whether it can do something with this block: such a side is chosen before others when it is placed */
    protected boolean suits(World w, BlockPos target, EnumFacing side) { return false; }

    @Override
    public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase p) {
        EnumFacing[] l = lookOrder(p);
        for (EnumFacing f : l) if (w.isBlockLoaded(pos.offset(f)) && suits(w, pos.offset(f), f.getOpposite())) return towards(getDefaultState(), f, p.getHorizontalFacing());
        return towards(getDefaultState(), p.isSneaking() ? l[0] : l[0].getOpposite(), p.getHorizontalFacing());
    }

    /** a field in the middle of the sides: opposite the target, and on top (with {@code both} below too) or, for a vertical target, in the picture's front */
    @Nullable
    public static Vec3d fieldSpot(IBlockState s, EnumFacing side, boolean both) {
        if (!(s.getBlock() instanceof BlockTargeted)) return null;
        EnumFacing t = target(s), f = s.getValue(ModernProps.FACING4);
        boolean on;
        if (side == t) on = false;
        else if (side == t.getOpposite()) on = true;
        else if (t.getAxis().isHorizontal()) on = side == EnumFacing.UP || side == EnumFacing.DOWN && both;
        else if (both) on = side.getAxis() == f.rotateY().getAxis();
        else on = (t == EnumFacing.UP ? side.getOpposite() : side) == f;
        return on ? ValueBoxes.onSide(side, 8, 8, 15.5) : null;
    }

    @Override
    public boolean wrenched(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumFacing side) {
        if (side.getAxis().isVertical()) return w.setBlockState(pos, s.withProperty(ModernProps.FACING4, s.getValue(ModernProps.FACING4).rotateY()), 3);
        EnumFacing n = target(s).rotateAround(side.getAxis());
        if (side.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE) n = n.getOpposite();
        return w.setBlockState(pos, towards(s, n, s.getValue(ModernProps.FACING4)), 3);
    }
}

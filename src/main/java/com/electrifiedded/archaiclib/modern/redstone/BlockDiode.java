/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.redstone;

import com.electrifiedded.archaiclib.modern.block.*;
import com.electrifiedded.archaiclib.modern.wrench.IWrenchable;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRedstoneDiode;
import net.minecraft.block.BlockRedstoneWire;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import java.util.Random;

/**
 * A plate that takes a signal at its back ("facing" looks there) and gives one at its front, like the repeater, which
 * 1.12 can only make as two blocks. Has "facing" and "powered"; {@link #output} says what comes out. After a change of
 * the output call {@link #tellFront}.
 */
public abstract class BlockDiode extends ModernBlock implements IWrenchable {
    private static final AxisAlignedBB PLATE = box(0, 0, 0, 16, 2, 16);

    public BlockDiode(ModernSpec s, IProperty<?>... more) {
        super(s, join(more));
        shape(PLATE);
    }
    private static IProperty<?>[] join(IProperty<?>[] more) {
        IProperty<?>[] l = new IProperty<?>[more.length + 2];
        l[0] = ModernProps.FACING4;
        l[1] = ModernProps.POWERED;
        System.arraycopy(more, 0, l, 2, more.length);
        return l;
    }

    protected abstract int output(IBlockAccess w, BlockPos pos, IBlockState s);
    protected int delay() { return 2; }

    /** "powered", for one that keeps it in its tile */
    protected boolean powered(World w, BlockPos pos, IBlockState s) { return s.getValue(ModernProps.POWERED); }
    protected void power(World w, BlockPos pos, IBlockState s, boolean on) { w.setBlockState(pos, s.withProperty(ModernProps.POWERED, on), 2); }

    // ---- input ----

    protected int input(World w, BlockPos pos, IBlockState s) {
        EnumFacing f = s.getValue(ModernProps.FACING4);
        return from(w, pos.offset(f), f);
    }
    /** @param f from the diode to {@code at} */
    protected static int from(World w, BlockPos at, EnumFacing f) {
        int i = w.getRedstonePower(at, f);
        IBlockState s = w.getBlockState(at);
        return i < 15 && s.getBlock() == Blocks.REDSTONE_WIRE ? Math.max(i, s.getValue(BlockRedstoneWire.POWER)) : i;
    }

    protected void check(World w, BlockPos pos, IBlockState s) {
        boolean on = powered(w, pos, s);
        if (on != input(w, pos, s) > 0) schedule(w, pos, s, on);
    }
    protected final void schedule(World w, BlockPos pos, IBlockState s, boolean on) {
        if (w.isBlockTickPending(pos, this)) return;
        IBlockState front = w.getBlockState(pos.offset(s.getValue(ModernProps.FACING4).getOpposite()));
        boolean first = (front.getBlock() instanceof BlockDiode || front.getBlock() instanceof BlockRedstoneDiode)
                && front.getValue(front.getBlock() instanceof BlockDiode ? ModernProps.FACING4 : BlockRedstoneDiode.FACING) != s.getValue(ModernProps.FACING4);
        w.updateBlockTick(pos, this, delay(), first ? -3 : on ? -2 : -1);
    }

    @Override
    public void updateTick(World w, BlockPos pos, IBlockState s, Random r) {
        boolean on = powered(w, pos, s), should = input(w, pos, s) > 0;
        if (on && !should) power(w, pos, s, false);
        else if (!on) {
            // a pulse shorter than the delay comes through too
            power(w, pos, s, true);
            if (!should) w.updateBlockTick(pos, this, delay(), -2);
        }
    }

    @Override
    public void neighborChanged(IBlockState s, World w, BlockPos pos, Block b, BlockPos from) {
        if (w.isRemote) return;
        if (stands(w, pos)) { check(w, pos, s); return; }
        dropBlockAsItem(w, pos, s, 0);
        w.setBlockToAir(pos);
    }

    // ---- output ----

    public void tellFront(World w, BlockPos pos, IBlockState s) {
        EnumFacing f = s.getValue(ModernProps.FACING4);
        BlockPos p = pos.offset(f.getOpposite());
        w.neighborChanged(p, this, pos);
        w.notifyNeighborsOfStateExcept(p, this, f);
    }
    @Override public void onBlockAdded(World w, BlockPos pos, IBlockState s) { super.onBlockAdded(w, pos, s); if (!w.isRemote) { tellFront(w, pos, s); check(w, pos, s); } }
    @Override public void breakBlock(World w, BlockPos pos, IBlockState s) { super.breakBlock(w, pos, s); tellFront(w, pos, s); }

    @Override public boolean canProvidePower(IBlockState s) { return true; }
    @Override public int getWeakPower(IBlockState s, IBlockAccess w, BlockPos pos, EnumFacing side) { return s.getValue(ModernProps.FACING4) == side ? output(w, pos, s) : 0; }
    @Override public int getStrongPower(IBlockState s, IBlockAccess w, BlockPos pos, EnumFacing side) { return getWeakPower(s, w, pos, side); }
    @Override public boolean canConnectRedstone(IBlockState s, IBlockAccess w, BlockPos pos, EnumFacing side) { return side != null && side.getAxis() == s.getValue(ModernProps.FACING4).getAxis(); }

    // ---- place ----

    private static boolean stands(World w, BlockPos pos) { return w.getBlockState(pos.down()).isTopSolid(); }
    @Override public boolean canPlaceBlockAt(World w, BlockPos pos) { return super.canPlaceBlockAt(w, pos) && stands(w, pos); }

    @Override
    public boolean wrenched(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumFacing side) {
        if (side.getAxis().isHorizontal()) return false;
        IBlockState n = s.withProperty(ModernProps.FACING4, s.getValue(ModernProps.FACING4).rotateY());
        w.setBlockState(pos, n, 3);
        tellFront(w, pos, s);
        tellFront(w, pos, n);
        check(w, pos, n);
        return true;
    }
}

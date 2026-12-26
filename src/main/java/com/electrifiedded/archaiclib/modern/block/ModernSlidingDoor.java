/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import javax.annotation.Nullable;

/** A door that slides (or folds) into the wall beside it. Its tile draws it, see {@code SlidingDoorRenderer}. Two side by side open together. */
public class ModernSlidingDoor extends ModernDoor {
    public final boolean folds;
    public ModernSlidingDoor(ModernSpec s, boolean folds) { super(s); this.folds = folds; }

    public static class Tile extends TileEntity implements ITickable {
        private float value, last;
        private boolean fresh = true;

        public boolean isOpen() { IBlockState s = world.getBlockState(pos); return s.getBlock() instanceof ModernSlidingDoor && s.getValue(OPEN); }
        /** 0 = closed */
        public float slid(float partial) { return last + (value - last) * partial; }

        @Override
        public void update() {
            float to = isOpen() ? 1 : 0;
            last = value;
            if (fresh) { fresh = false; value = last = to; return; }
            if (value == to) return;
            value = to > value ? Math.min(to, value + .15f) : Math.max(to, value - .15f);
            if (value == 0 && !world.isRemote) world.playSound(null, pos, SoundEvents.BLOCK_IRON_DOOR_CLOSE, SoundCategory.BLOCKS, .5f, 1);
        }
        @Override public boolean shouldRefresh(World w, BlockPos p, IBlockState a, IBlockState b) { return a.getBlock() != b.getBlock(); }
        @Override public AxisAlignedBB getRenderBoundingBox() { return new AxisAlignedBB(pos.add(-1, 0, -1), pos.add(2, 2, 2)); }
    }

    /** the way it goes when it opens */
    public static EnumFacing slidesTo(IBlockState s) { EnumFacing f = s.getValue(FACING).rotateY(); return s.getValue(HINGE) == EnumHingePosition.LEFT ? f.getOpposite() : f; }

    @Override public boolean hasTileEntity(IBlockState s) { return s.getValue(HALF) == EnumDoorHalf.LOWER; }
    @Override public TileEntity createTileEntity(World w, IBlockState s) { return new Tile(); }
    @Override public EnumBlockRenderType getRenderType(IBlockState s) { return EnumBlockRenderType.ENTITYBLOCK_ANIMATED; }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos pos) {
        s = s.getActualState(w, pos);
        AxisAlignedBB shut = ModernShapes.fromSouth(box, s.getValue(FACING));
        if (!s.getValue(OPEN)) return shut;
        EnumFacing d = slidesTo(s);
        double x0 = shut.minX, x1 = shut.maxX, z0 = shut.minZ, z1 = shut.maxZ;
        switch (d) { case EAST: x0 = 13 / 16d; break; case WEST: x1 = 3 / 16d; break; case SOUTH: z0 = 13 / 16d; break; default: z1 = 3 / 16d; }
        return new AxisAlignedBB(x0, 0, z0, x1, 1, z1);
    }
    private static final AxisAlignedBB box = new AxisAlignedBB(0, 0, 0, 1, 1, 3 / 16d);

    @Nullable
    private BlockPos partner(World w, BlockPos lower) {
        IBlockState s = w.getBlockState(lower).getActualState(w, lower);
        BlockPos o = lower.offset(slidesTo(s).getOpposite());
        IBlockState t = w.getBlockState(o);
        if (t.getBlock() != this || t.getValue(HALF) != EnumDoorHalf.LOWER) return null;
        t = t.getActualState(w, o);
        return t.getValue(FACING) == s.getValue(FACING) && t.getValue(HINGE) != s.getValue(HINGE) ? o : null;
    }

    private void open(World w, BlockPos lower, boolean open) {
        IBlockState s = w.getBlockState(lower);
        if (s.getBlock() != this || s.getValue(OPEN) == open) return;
        w.setBlockState(lower, s.withProperty(OPEN, open), 10);
        w.markBlockRangeForRenderUpdate(lower, lower.up());
    }

    @Override
    public void toggleDoor(World w, BlockPos pos, boolean open) {
        IBlockState s = w.getBlockState(pos);
        if (s.getBlock() != this) return;
        BlockPos l = s.getValue(HALF) == EnumDoorHalf.LOWER ? pos : pos.down();
        if (w.getBlockState(l).getBlock() != this || w.getBlockState(l).getValue(OPEN) == open) return;
        BlockPos p = partner(w, l);
        open(w, l, open);
        if (p != null) open(w, p, open);
        if (open) w.playSound(null, l, SoundEvents.BLOCK_IRON_DOOR_OPEN, SoundCategory.BLOCKS, 1, .9f + w.rand.nextFloat() * .1f);
    }

    @Override
    public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing f, float hx, float hy, float hz) {
        if (w.isRemote) return true;
        BlockPos l = s.getValue(HALF) == EnumDoorHalf.LOWER ? pos : pos.down();
        IBlockState t = w.getBlockState(l);
        if (t.getBlock() != this) return false;
        toggleDoor(w, l, !t.getValue(OPEN));
        return true;
    }

    private boolean powered(World w, BlockPos lower) { return w.isBlockPowered(lower) || w.isBlockPowered(lower.up()); }

    @Override
    public void neighborChanged(IBlockState s, World w, BlockPos pos, Block from, BlockPos at) {
        boolean low = s.getValue(HALF) == EnumDoorHalf.LOWER;
        BlockPos l = low ? pos : pos.down();
        IBlockState up = w.getBlockState(l.up());
        if (up.getBlock() != this || w.getBlockState(l).getBlock() != this) {
            // one half is gone: the lower one drops the door
            if (low && !w.isRemote) dropBlockAsItem(w, pos, s, 0);
            w.setBlockToAir(pos);
            return;
        }
        if (w.isRemote || from == this) return;
        BlockPos p = partner(w, l);
        boolean on = powered(w, l) || p != null && powered(w, p);
        if (on == up.getValue(POWERED)) return;
        w.setBlockState(l.up(), up.withProperty(POWERED, on), 2);
        if (p != null) { IBlockState pu = w.getBlockState(p.up()); if (pu.getBlock() == this) w.setBlockState(p.up(), pu.withProperty(POWERED, on), 2); }
        toggleDoor(w, l, on);
    }
}

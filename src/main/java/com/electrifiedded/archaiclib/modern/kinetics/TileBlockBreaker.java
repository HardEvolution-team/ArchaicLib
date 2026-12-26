/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import com.electrifiedded.archaiclib.modern.world.BlockCutter;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.*;
import net.minecraft.util.math.*;

import java.util.concurrent.atomic.AtomicInteger;

/** Breaks the block before it (drill, saw); the faster it turns, the sooner. */
public abstract class TileBlockBreaker extends TileKinetic {
    private static final AtomicInteger IDS = new AtomicInteger();
    private static final int LOOK = 10;
    /** of the cracks; negative ones are free */
    private final int breaker = -1000 - IDS.incrementAndGet();
    private int wait, progress;
    @javax.annotation.Nullable private BlockPos cracked;

    protected abstract BlockPos breakPlace();
    protected boolean breaks() { return true; }
    protected boolean canBreak(BlockPos p, IBlockState s, float hardness) { return BlockCutter.breakable(s, hardness); }
    /** break it now */
    protected void broken(BlockPos p, IBlockState s) {
        BlockCutter.destroy(world, p, 1, i -> BlockCutter.drop(world, p.getX() + .5 + (world.rand.nextFloat() - .5) * .25, p.getY() + .5 + (world.rand.nextFloat() - .5) * .25,
                p.getZ() + .5 + (world.rand.nextFloat() - .5) * .25, i, 0, 0, 0));
    }
    /** something has changed there */
    public void lookAgain() { if (progress == 0) wait = Math.min(wait, 1); }

    private void crack(int n) {
        if (cracked != null) world.sendBlockBreakProgress(breaker, cracked, n);
        if (n < 0) cracked = null;
    }
    private void reset() { if (progress != 0) { progress = 0; crack(-1); } }

    @Override
    protected void kineticTick() {
        if (!breaks() || speed() == 0) { reset(); return; }
        if (wait-- > 0) return;
        BlockPos p = breakPlace();
        IBlockState s = world.isBlockLoaded(p) ? world.getBlockState(p) : net.minecraft.init.Blocks.AIR.getDefaultState();
        float hard = s.getBlockHardness(world, p);
        if (!canBreak(p, s, hard)) { reset(); wait = LOOK; return; }
        float force = Math.abs(speed()) / 100;
        progress += hard <= 0 ? 10 : MathHelper.clamp((int) (force / hard), 1, 10 - progress);
        world.playSound(null, pos, s.getBlock().getSoundType(s, world, p, null).getHitSound(), SoundCategory.BLOCKS, .25f, 1);
        cracked = p;
        if (progress >= 10) {
            progress = 0;
            crack(-1);
            wait = LOOK;
            broken(p, s);
            return;
        }
        wait = (int) (hard / force);
        crack(progress);
    }

    @Override
    public void invalidate() {
        if (world != null && !world.isRemote && progress != 0) reset();
        super.invalidate();
    }

    /** a mob or player in the blades */
    public static float damage(float rpm) {
        float n = Math.abs(rpm);
        return MathHelper.clamp(Math.min(n / 16, 2) + Math.min(n / 32, 4) + Math.min(n / 64, 4), 1, 10);
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound t) { t.setInteger("Progress", progress); return super.writeToNBT(t); }
    @Override public void readFromNBT(NBTTagCompound t) { super.readFromNBT(t); progress = t.getInteger("Progress"); }
}

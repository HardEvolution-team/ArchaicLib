/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import javax.annotation.Nullable;

/**
 * The fluid part of a pipe tile. The tile calls {@link #tick} on both sides, {@link #write} and {@link #read}; the block
 * calls {@link PipeGraph} when it is placed, broken or its surroundings change.
 */
public abstract class PipeFlow {
    /** pumps get a tick to spread their pressure, then all pipes one to turn their streams, before any stream is cut */
    private enum Phase { WAIT, FLIP, RUN }

    protected final TileEntity tile;
    private PipeSide[] sides;
    private Phase phase = Phase.WAIT;

    protected PipeFlow(TileEntity t) { tile = t; }

    /** may be asked with the state the block had before it was removed, or with one of another block */
    public abstract boolean opens(IBlockState s, EnumFacing side);
    /** could be connected from that side; a pipe that bends always says yes */
    public boolean joins(IBlockState s, EnumFacing side) { return opens(s, side); }
    /** false: this fluid does not come in through that side */
    public boolean lets(FluidStack f, EnumFacing side) { return true; }

    protected IBlockState state() { return tile.getWorld().getBlockState(tile.getPos()); }
    private void changed() { ((IPipeHost) tile).pipeChanged(); }

    private PipeSide[] sides() {
        if (sides != null) return sides;
        PipeSide[] l = new PipeSide[6];
        IBlockState s = state();
        for (EnumFacing d : EnumFacing.VALUES) if (opens(s, d)) l[d.getIndex()] = new PipeSide(d);
        return sides = l;
    }

    @Nullable public PipeSide side(EnumFacing d) { return sides()[d.getIndex()]; }
    @Nullable public PipeSide.Flow flow(EnumFacing d) { PipeSide s = side(d); return s == null ? null : s.flow; }
    @Nullable FluidStack givesOut(EnumFacing d) { PipeSide s = side(d); return s == null ? null : s.givesOut(); }
    boolean pressed() { for (PipeSide s : sides()) if (s != null && s.pressed()) return true; return false; }

    void press(EnumFacing d, boolean inbound, float p) {
        PipeSide s = side(d);
        if (s == null) return;
        if (inbound) s.in += p; else s.out += p;
        changed();
    }

    /** for a machine that drives a fixed way of pipes itself: sets the pressure in at one side and out at another, without adding up */
    public void drive(EnumFacing in, EnumFacing out, float p) {
        PipeSide a = side(in), b = side(out);
        if (a == null || b == null || a.in == p && a.out == 0 && b.out == p && b.in == 0) return;
        a.in = p; a.out = 0;
        b.out = p; b.in = 0;
        changed();
    }
    /** takes the pressure of {@link #drive} away */
    public void relax() { wipe(state()); }

    /** no pressure, look at the surroundings again */
    void wipe(IBlockState st) {
        sides();
        for (EnumFacing d : EnumFacing.VALUES) {
            int i = d.getIndex();
            if (!opens(st, d)) sides[i] = null;
            else if (sides[i] == null) sides[i] = new PipeSide(d);
            if (sides[i] != null) sides[i].wipe();
        }
        phase = Phase.WAIT;
        changed();
    }

    public void tick() {
        World w = tile.getWorld();
        BlockPos pos = tile.getPos();
        PipeSide[] l = sides();
        if (phase == Phase.WAIT) { phase = Phase.FLIP; return; }
        boolean tell = false;
        if (!w.isRemote) for (PipeSide s : l) if (s != null) { tell |= s.flip(); s.findSource(w, pos); }
        if (phase == Phase.FLIP) { phase = Phase.RUN; if (tell) changed(); return; }
        if (!w.isRemote) {
            FluidStack inside = null;
            PipeSide only = null;
            for (PipeSide s : l) {
                FluidStack f = s == null ? null : s.brings();
                if (f == null) continue;
                if (inside == null) { only = s; inside = f; }
                else if (inside.isFluidEqual(f)) only = null;
                else { PipeReactions.inPipe(w, pos, inside, f); return; }
            }
            for (PipeSide s : l) if (s != null) tell |= s.run(w, pos, s == only ? null : inside, f -> lets(f, s.side));
            if (tell) changed();
        }
        for (PipeSide s : l) if (s != null) s.advance(w, pos);
    }

    /** another block takes over what flows here (glass, casing) */
    public void takeOver(PipeFlow old) { sides = old.sides; phase = Phase.WAIT; }

    public NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        if (sides != null) for (PipeSide s : sides) if (s != null) t.setTag(s.side.getName(), s.write());
        return t;
    }

    public void read(NBTTagCompound t) {
        boolean client = tile.getWorld() != null && tile.getWorld().isRemote;
        if (t.isEmpty()) { sides = null; return; }
        PipeSide[] l = sides == null ? new PipeSide[6] : sides;
        for (EnumFacing d : EnumFacing.VALUES) {
            int i = d.getIndex();
            if (!t.hasKey(d.getName())) { l[i] = null; continue; }
            if (l[i] == null) l[i] = new PipeSide(d);
            l[i].read(t.getCompoundTag(d.getName()), tile.getPos(), client);
        }
        sides = l;
    }
}

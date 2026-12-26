package com.electrifiedded.archaiclib.modern.fluid;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.capability.*;

import javax.annotation.Nullable;

/** Several small tanks side by side, each with another fluid: one fluid never fills two of them. */
public class FluidRow implements IFluidHandler {
    public final FluidTank[] tanks;
    /** false: nobody outside may fill it, only {@link #put} */
    public final boolean open;

    public FluidRow(int n, int capacity, boolean open, Runnable changed) {
        this.open = open;
        tanks = new FluidTank[n];
        for (int i = 0; i < n; i++) tanks[i] = new FluidTank(capacity) { @Override protected void onContentsChanged() { changed.run(); } };
    }

    public boolean isEmpty() {
        for (FluidTank t : tanks) if (t.getFluidAmount() > 0) return false;
        return true;
    }

    /** @return amount that went in */
    public int put(@Nullable FluidStack s, boolean really) {
        if (s == null || s.amount <= 0) return 0;
        for (FluidTank t : tanks) if (t.getFluidAmount() > 0 && t.getFluid().isFluidEqual(s)) return t.fillInternal(s, really);
        for (FluidTank t : tanks) if (t.getFluidAmount() == 0) return t.fillInternal(s, really);
        return 0;
    }

    @Override public int fill(FluidStack s, boolean really) { return open ? put(s, really) : 0; }

    @Nullable
    @Override
    public FluidStack drain(FluidStack s, boolean really) {
        if (s != null) for (FluidTank t : tanks) if (t.getFluidAmount() > 0 && t.getFluid().isFluidEqual(s)) return t.drainInternal(s.amount, really);
        return null;
    }

    @Nullable
    @Override
    public FluidStack drain(int max, boolean really) {
        for (FluidTank t : tanks) if (t.getFluidAmount() > 0) return t.drainInternal(max, really);
        return null;
    }

    @Override
    public IFluidTankProperties[] getTankProperties() {
        IFluidTankProperties[] p = new IFluidTankProperties[tanks.length];
        for (int i = 0; i < p.length; i++) p[i] = new FluidTankProperties(tanks[i].getFluid(), tanks[i].getCapacity(), open, true);
        return p;
    }

    public NBTTagList write() {
        NBTTagList l = new NBTTagList();
        for (FluidTank t : tanks) l.appendTag(t.writeToNBT(new NBTTagCompound()));
        return l;
    }

    public void read(NBTTagList l) {
        for (int i = 0; i < tanks.length; i++) {
            tanks[i].setFluid(null);
            if (i < l.tagCount() && !l.getCompoundTagAt(i).hasKey("Empty")) tanks[i].setFluid(FluidStack.loadFluidStackFromNBT(l.getCompoundTagAt(i)));
        }
    }
}

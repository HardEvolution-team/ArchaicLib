package com.electrifiedded.archaiclib.flux.compat.galacticraft;

import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.api.FluxUtil;
import com.electrifiedded.archaiclib.flux.core.Backflow;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.energy.IEnergyStorage;

/** The FE side between a Galacticraft wire and its neighbour. Energy that just came from {@code to} does not go back. */
record GuardedStorage(IEnergyStorage target, World world, BlockPos from, BlockPos to) implements IEnergyStorage {
    @Override public int receiveEnergy(int amount, boolean simulate) {
        Backflow flow = Backflow.of(world);
        long now = world.getTotalWorldTime();
        int allowed = FluxUtil.toInt(amount - FluxUnit.HYEU.fromQuanta(flow.recent(to, from, now)));
        if (allowed <= 0) return 0;
        int accepted = target.receiveEnergy(allowed, simulate);
        if (!simulate && accepted > 0) flow.sent(from, to, FluxUnit.HYEU.toQuanta(accepted), now);
        return accepted;
    }

    @Override public int extractEnergy(int amount, boolean simulate) { return target.extractEnergy(amount, simulate); }
    @Override public int getEnergyStored() { return target.getEnergyStored(); }
    @Override public int getMaxEnergyStored() { return target.getMaxEnergyStored(); }
    @Override public boolean canExtract() { return target.canExtract(); }
    @Override public boolean canReceive() { return target.canReceive(); }
}

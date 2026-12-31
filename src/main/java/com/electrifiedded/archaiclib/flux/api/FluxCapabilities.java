package com.electrifiedded.archaiclib.flux.api;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityInject;
import net.minecraftforge.common.capabilities.CapabilityManager;

public final class FluxCapabilities {

    @CapabilityInject(IFluxStorage.class)
    public static Capability<IFluxStorage> FLUX = null;

    private FluxCapabilities() {}

    public static void register() {
        CapabilityManager.INSTANCE.register(IFluxStorage.class, new Capability.IStorage<IFluxStorage>() {
            @Override
            public NBTBase writeNBT(Capability<IFluxStorage> capability, IFluxStorage instance, EnumFacing side) {
                return instance instanceof FluxBuffer b ? b.writeToNBT(new NBTTagCompound()) : new NBTTagCompound();
            }

            @Override
            public void readNBT(Capability<IFluxStorage> capability, IFluxStorage instance, EnumFacing side, NBTBase nbt) {
                if (instance instanceof FluxBuffer b && nbt instanceof NBTTagCompound tag) b.readFromNBT(tag);
            }
        }, () -> new FluxBuffer(100_000 * FluxUnit.QUANTA_PER_HYEU));
    }
}

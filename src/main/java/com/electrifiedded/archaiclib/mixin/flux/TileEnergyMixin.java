package com.electrifiedded.archaiclib.mixin.flux;

import com.electrifiedded.archaiclib.flux.api.FluxCapabilities;
import com.electrifiedded.archaiclib.flux.api.IFluxStorage;
import com.electrifiedded.archaiclib.flux.core.Ports;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds the energy side of {@link Ports} to blocks that have none of their own for that capability. */
@Mixin(TileEntity.class)
public abstract class TileEnergyMixin {
    @Unique
    private IFluxStorage uf$port(Capability<?> cap, EnumFacing side) {
        if (cap == null || (cap != FluxCapabilities.FLUX && cap != CapabilityEnergy.ENERGY)) return null;
        IFluxStorage storage = Ports.find((TileEntity) (Object) this, side);
        if (cap == CapabilityEnergy.ENERGY && !(storage instanceof IEnergyStorage)) return null;
        return storage;
    }

    @Inject(method = "hasCapability", at = @At("RETURN"), cancellable = true, remap = false)
    private void uf$has(Capability<?> cap, EnumFacing side, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && uf$port(cap, side) != null) cir.setReturnValue(true);
    }

    @Inject(method = "getCapability", at = @At("RETURN"), cancellable = true, remap = false)
    private void uf$get(Capability<?> cap, EnumFacing side, CallbackInfoReturnable<Object> cir) {
        if (cir.getReturnValue() != null) return;
        IFluxStorage storage = uf$port(cap, side);
        if (storage != null) cir.setReturnValue(storage);
    }
}

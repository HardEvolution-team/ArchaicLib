package com.electrifiedded.archaiclib.haev.api.thermal;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityInject;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;

import javax.annotation.Nullable;

/**
 * Registration + access point for the item {@link ITemperature} capability, mirroring
 * {@code EnergyCapability}. Call {@link #register()} once in mod pre-init.
 *
 * <p>The nested {@link Provider} is what gets attached to every {@link net.minecraft.item.ItemStack}
 * via an {@code AttachCapabilitiesEvent}. It is {@link ICapabilitySerializable}, and crucially it
 * serializes the temperature <b>quantized to a whole degree</b>: two stacks that have equilibrated
 * to the same spot round to the same NBT and so re-stack in vanilla, even though each keeps an exact
 * live float for the simulation. Unset stacks write nothing, so a never-simulated item has empty
 * capability NBT and stacks freely.
 */
public final class TemperatureCapability {

    private TemperatureCapability() {}

    /** The capability token. Non-null after {@link #register()} runs in pre-init. */
    @CapabilityInject(ITemperature.class)
    public static Capability<ITemperature> TEMPERATURE = null;

    public static void register() {
        CapabilityManager.INSTANCE.register(ITemperature.class, new Storage(), TemperatureStore::new);
    }

    /** NBT (de)serializer used by the default factory; the {@link Provider} does the real work. */
    private static final class Storage implements Capability.IStorage<ITemperature> {
        @Nullable
        @Override
        public NBTBase writeNBT(Capability<ITemperature> cap, ITemperature inst, EnumFacing side) {
            NBTTagCompound tag = new NBTTagCompound();
            if (inst.isSet()) tag.setShort("c", quantize(inst.getCelsius()));
            return tag;
        }

        @Override
        public void readNBT(Capability<ITemperature> cap, ITemperature inst, EnumFacing side, NBTBase nbt) {
            if (nbt instanceof NBTTagCompound tag && tag.hasKey("c")) {
                inst.setCelsius(tag.getShort("c"));
            }
        }
    }

    /**
     * Per-ItemStack capability holder + serializer. Serializes the temperature quantized to whole °C
     * (clamped to a short's range) so equilibrated stacks share NBT and merge.
     */
    public static final class Provider implements ICapabilitySerializable<NBTTagCompound> {

        private final ITemperature store = new TemperatureStore();

        public ITemperature store() { return store; }

        @Override
        public boolean hasCapability(Capability<?> capability, @Nullable EnumFacing facing) {
            return capability == TEMPERATURE;
        }

        @Nullable
        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, @Nullable EnumFacing facing) {
            return capability == TEMPERATURE ? (T) store : null;
        }

        @Override
        public NBTTagCompound serializeNBT() {
            NBTTagCompound tag = new NBTTagCompound();
            if (store.isSet()) tag.setShort("c", quantize(store.getCelsius()));
            return tag;
        }

        @Override
        public void deserializeNBT(NBTTagCompound tag) {
            if (tag.hasKey("c")) store.setCelsius(tag.getShort("c"));
        }
    }

    /** Whole-degree quantization, clamped to a short. ponytail: the quantum is the stacking knob. */
    private static short quantize(float c) {
        int r = Math.round(c);
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, r));
    }
}

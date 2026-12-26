package com.electrifiedded.archaiclib.haev.api.energy;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityInject;
import net.minecraftforge.common.capabilities.CapabilityManager;

import javax.annotation.Nullable;

/**
 * Registration + access point for the HellYeah energy {@link Capability}. Call {@link #register()}
 * once during mod pre-init (before any tile tries to expose the capability).
 *
 * <p>The {@link #ENERGY} token is injected by Forge after registration; use it in tiles'
 * {@code hasCapability}/{@code getCapability} and when querying neighbours:
 * <pre>{@code
 * if (te.hasCapability(EnergyCapability.ENERGY, side)) {
 *     IHellYeahEnergyStorage store = te.getCapability(EnergyCapability.ENERGY, side);
 * }
 * }</pre>
 */
public final class EnergyCapability {

    private EnergyCapability() {}

    /** The capability token. Non-null after {@link #register()} has run during pre-init. */
    @CapabilityInject(IHellYeahEnergyStorage.class)
    public static Capability<IHellYeahEnergyStorage> ENERGY = null;

    /** Register the capability with Forge. Idempotent-safe to call once from pre-init. */
    public static void register() {
        CapabilityManager.INSTANCE.register(
                IHellYeahEnergyStorage.class,
                new Storage(),
                DefaultImpl::new);
    }

    /**
     * Default NBT (de)serializer for the capability. Only persists the stored amount as an exact
     * string; capacity/throughput belong to the owning object's own construction. Storages that
     * need richer persistence (like {@link EnergyStorage}) serialize themselves and ignore this.
     */
    private static final class Storage implements Capability.IStorage<IHellYeahEnergyStorage> {
        @Nullable
        @Override
        public NBTBase writeNBT(Capability<IHellYeahEnergyStorage> capability,
                                IHellYeahEnergyStorage instance, EnumFacing side) {
            return new NBTTagString(instance.getStored().toStorageString());
        }

        @Override
        public void readNBT(Capability<IHellYeahEnergyStorage> capability,
                            IHellYeahEnergyStorage instance, EnumFacing side, NBTBase nbt) {
            if (!(instance instanceof EnergyStorage store) || !(nbt instanceof NBTTagString str)) {
                return;
            }
            Energy target = Energy.parse(str.getString());
            // Re-drive through receive so we respect capacity; clear first.
            store.extract(Energy.MAX, false);
            store.receive(target, false);
        }
    }

    /** A minimal standalone storage used as the capability's default factory instance. */
    private static final class DefaultImpl extends EnergyStorage {
        DefaultImpl() {
            super(Energy.of(1_000_000L));
        }
    }
}

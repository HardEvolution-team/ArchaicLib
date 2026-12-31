package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.Reference;
import com.electrifiedded.archaiclib.flux.api.FluxCapabilities;
import com.electrifiedded.archaiclib.flux.api.FluxForgeStorage;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;

/** Gives Forge Energy to items that keep their charge in another mod's format. */
public final class ItemPorts {
    private ItemPorts() {}

    private static final ResourceLocation KEY = new ResourceLocation(Reference.MOD_ID, "unified_flux");

    private record Entry(Predicate<Item> matches, Function<ItemStack, FluxForgeStorage> open) {}

    private static final List<Entry> ENTRIES = new CopyOnWriteArrayList<>();

    /** {@code open} may return {@code null} for a stack of a matching item that holds no energy. */
    public static void add(Predicate<Item> matches, Function<ItemStack, FluxForgeStorage> open) {
        ENTRIES.add(new Entry(matches, open));
    }

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<ItemStack> event) {
        ItemStack stack = event.getObject();
        Item item = stack.getItem();
        for (Entry entry : ENTRIES) {
            if (!entry.matches.test(item)) continue;
            event.addCapability(KEY, new Provider(stack, entry.open));
            return;
        }
    }

    private record Provider(ItemStack stack, Function<ItemStack, FluxForgeStorage> open) implements ICapabilityProvider {
        @Override public boolean hasCapability(Capability<?> cap, EnumFacing side) { return getCapability(cap, side) != null; }

        @Override @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, EnumFacing side) {
            return cap != null && (cap == CapabilityEnergy.ENERGY || cap == FluxCapabilities.FLUX) ? (T) open.apply(stack) : null;
        }
    }
}

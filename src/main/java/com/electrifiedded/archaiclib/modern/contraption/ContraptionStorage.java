/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidHandlerConcatenate;
import net.minecraftforge.fluids.capability.templates.EmptyFluidHandler;
import net.minecraftforge.items.*;
import net.minecraftforge.items.wrapper.*;

import javax.annotation.Nullable;
import java.util.*;

/** Chests, vaults and tanks on a contraption, reachable for its parts and through storage interfaces. Server. */
public final class ContraptionStorage {
    private final Contraption c;
    /** contents that come from elsewhere (chest minecart) */
    private final List<IItemHandler> more = new ArrayList<>();
    @Nullable private Map<BlockPos, IItemHandler> items;
    private final Map<BlockPos, IFluidHandler> fluids = new LinkedHashMap<>();
    private final Map<BlockPos, IInventory> chests = new HashMap<>();
    @Nullable private IItemHandler allItems;
    @Nullable private IFluidHandler allFluids;

    ContraptionStorage(Contraption c) { this.c = c; }

    private boolean open() {
        if (items != null) return true;
        if (c.home() == null || c.home().isRemote) return false;
        items = new LinkedHashMap<>();
        for (MovedBlock b : c.blocks.values()) {
            if (b.nbt == null) continue;
            TileEntity t = c.world().getTileEntity(b.pos);
            Object o = t == null ? null : MoveRules.contents(t);
            if (o instanceof IInventory) { chests.put(b.pos, (IInventory) o); o = new InvWrapper((IInventory) o); }
            if (o instanceof IItemHandler) items.put(b.pos, (IItemHandler) o);
            if (o instanceof IFluidHandler) fluids.put(b.pos, (IFluidHandler) o);
        }
        return true;
    }
    public void add(IItemHandler h) { more.add(h); allItems = null; }

    public IItemHandler items() {
        if (!open()) return EmptyHandler.INSTANCE;
        if (allItems != null) return allItems;
        List<IItemHandler> l = new ArrayList<>(items.values());
        l.addAll(more);
        return allItems = new Joined(l);
    }
    public IFluidHandler fluids() {
        if (!open()) return EmptyFluidHandler.INSTANCE;
        return allFluids != null ? allFluids : (allFluids = new FluidHandlerConcatenate(fluids.values().toArray(new IFluidHandler[0])));
    }
    @Nullable public IItemHandler itemsAt(BlockPos p) { return open() ? items.get(p) : null; }
    @Nullable public IInventory chestAt(BlockPos p) { return open() ? chests.get(p) : null; }

    /** @return what does not fit */
    public ItemStack insert(ItemStack s, boolean simulate) { return ItemHandlerHelper.insertItemStacked(items(), s, simulate); }
    public ItemStack take(java.util.function.Predicate<ItemStack> test, int most, boolean simulate) { return com.electrifiedded.archaiclib.modern.logistics.ItemMoves.take(items(), test, most, simulate); }
    @Nullable public FluidStack drain(FluidStack f, boolean really) { return fluids().drain(f, really); }

    /** back into the data of the blocks */
    void save() {
        if (items == null) return;
        Set<BlockPos> l = new HashSet<>(items.keySet());
        l.addAll(fluids.keySet());
        for (BlockPos p : l) {
            TileEntity t = c.world().known(p);
            MovedBlock b = c.blocks.get(p);
            if (t == null || b == null) continue;
            net.minecraft.nbt.NBTBase o = b.nbt == null ? null : b.nbt.getTag("MovedOrigin");
            b.nbt = MoveRules.nbtOf(t);
            if (o != null) b.nbt.setTag("MovedOrigin", o);
        }
    }

    /** several inventories as one; CombinedInvWrapper wants modifiable ones */
    private static final class Joined implements IItemHandler {
        private final List<IItemHandler> l;
        Joined(List<IItemHandler> l) { this.l = l; }
        @Override public int getSlots() { int n = 0; for (IItemHandler h : l) n += h.getSlots(); return n; }
        private <T> T at(int slot, java.util.function.BiFunction<IItemHandler, Integer, T> f, T none) { for (IItemHandler h : l) { int n = h.getSlots(); if (slot < n) return f.apply(h, slot); slot -= n; } return none; }
        @Override public ItemStack getStackInSlot(int s) { return at(s, IItemHandler::getStackInSlot, ItemStack.EMPTY); }
        @Override public ItemStack insertItem(int s, ItemStack i, boolean sim) { return at(s, (h, n) -> h.insertItem(n, i, sim), i); }
        @Override public ItemStack extractItem(int s, int c, boolean sim) { return at(s, (h, n) -> h.extractItem(n, c, sim), ItemStack.EMPTY); }
        @Override public int getSlotLimit(int s) { return at(s, IItemHandler::getSlotLimit, 64); }
    }
}

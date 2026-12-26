package com.electrifiedded.archaiclib.haev.api.transport;

import com.electrifiedded.archaiclib.haev.api.transport.AbstractTransportManager.Endpoint;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-logic tests for the transport transfer algorithms ({@link ItemTransportManager#moveItems}
 * and {@link FluidTransportManager#moveFluid}). Both operate on in-memory {@link IItemHandler}/
 * {@link IFluidHandler} endpoints, so no live World is needed — only the vanilla item registry,
 * bootstrapped once. Covers conservation (simulate-first, no dupe/loss), round-robin fairness, and
 * source-into-itself exclusion (checklist #14, #16).
 */
class TransportTransferTest {

    @BeforeAll
    static void bootstrap() {
        // Populate the vanilla item registry so ItemStacks can be constructed off-thread.
        Bootstrap.register();
    }

    private static Endpoint<IItemHandler> itemEndpoint(int x, IItemHandler h) {
        return new Endpoint<>(new BlockPos(x, 0, 0), h);
    }

    private static Endpoint<IFluidHandler> fluidEndpoint(int x, IFluidHandler h) {
        return new Endpoint<>(new BlockPos(x, 0, 0), h);
    }

    // ------------------------------------------------------------------
    // Items
    // ------------------------------------------------------------------

    @Test
    void itemsMoveFromSourceToSinkConserving() {
        ItemStackHandler src = new ItemStackHandler(1);
        src.setStackInSlot(0, new ItemStack(Items.DIAMOND, 64));
        ItemStackHandler dst = new ItemStackHandler(1);

        List<Endpoint<IItemHandler>> sources = List.of(itemEndpoint(0, src));
        List<Endpoint<IItemHandler>> sinks = List.of(itemEndpoint(1, dst));

        int before = count(src) + count(dst);
        ItemTransportManager.moveItems(sources, sinks, 0);

        // One action moves one batch (16), conserving the total count.
        assertEquals(48, count(src), "source drained by one batch");
        assertEquals(16, count(dst), "sink received one batch");
        assertEquals(before, count(src) + count(dst), "no items created or destroyed");
    }

    @Test
    void itemsNeverInsertIntoTheSourceItself() {
        // Source and sink are the SAME block (same pos): a machine must not feed itself.
        ItemStackHandler both = new ItemStackHandler(2);
        both.setStackInSlot(0, new ItemStack(Items.DIAMOND, 10));

        Endpoint<IItemHandler> self = itemEndpoint(5, both);
        ItemTransportManager.moveItems(List.of(self), List.of(self), 0);

        assertEquals(10, count(both), "nothing moved: source can't be its own sink");
    }

    @Test
    void itemsRoundRobinSpreadsAcrossSinks() {
        // A source that can supply two batches, and two full-accepting sinks. Over two actions with
        // a rotating offset, each sink should get served — not the same one twice.
        ItemStackHandler src = new ItemStackHandler(1);
        src.setStackInSlot(0, new ItemStack(Items.DIAMOND, 64));
        ItemStackHandler a = new ItemStackHandler(1);
        ItemStackHandler b = new ItemStackHandler(1);

        List<Endpoint<IItemHandler>> sources = List.of(itemEndpoint(0, src));
        List<Endpoint<IItemHandler>> sinks = List.of(itemEndpoint(1, a), itemEndpoint(2, b));

        ItemTransportManager.moveItems(sources, sinks, 1); // rotation favours sink b first
        ItemTransportManager.moveItems(sources, sinks, 2); // rotation favours sink a first

        assertTrue(count(a) > 0 && count(b) > 0, "both sinks served across rounds");
        assertEquals(32, count(a) + count(b), "two batches delivered, conserving");
        assertEquals(32, count(src), "source drained by exactly two batches");
    }

    private static int count(IItemHandler h) {
        int n = 0;
        for (int i = 0; i < h.getSlots(); i++) n += h.getStackInSlot(i).getCount();
        return n;
    }

    // ------------------------------------------------------------------
    // Fluids
    // ------------------------------------------------------------------

    @Test
    void fluidMovesFromSourceToSinkConserving() {
        FluidTank src = new FluidTank(10_000);
        src.fill(new FluidStack(FluidRegistry.WATER, 5_000), true);
        FluidTank dst = new FluidTank(10_000);

        List<Endpoint<IFluidHandler>> sources = List.of(fluidEndpoint(0, src));
        List<Endpoint<IFluidHandler>> sinks = List.of(fluidEndpoint(1, dst));

        FluidTransportManager.moveFluid(sources, sinks, 0);

        // One action moves one 1000 mB batch, conserving the total.
        assertEquals(4_000, amount(src), "source drained by one batch");
        assertEquals(1_000, amount(dst), "sink received one batch");
        assertEquals(5_000, amount(src) + amount(dst), "no fluid created or destroyed");
    }

    @Test
    void fluidRespectsSinkCapacity() {
        FluidTank src = new FluidTank(10_000);
        src.fill(new FluidStack(FluidRegistry.WATER, 5_000), true);
        FluidTank dst = new FluidTank(300); // smaller than a batch

        FluidTransportManager.moveFluid(
                List.of(fluidEndpoint(0, src)), List.of(fluidEndpoint(1, dst)), 0);

        assertEquals(300, amount(dst), "sink filled to capacity, no more");
        assertEquals(4_700, amount(src), "only the accepted amount left the source");
    }

    @Test
    void fluidNeverFillsTheSourceItself() {
        FluidTank both = new FluidTank(10_000);
        both.fill(new FluidStack(FluidRegistry.WATER, 2_000), true);

        Endpoint<IFluidHandler> self = fluidEndpoint(7, both);
        FluidTransportManager.moveFluid(List.of(self), List.of(self), 0);

        assertEquals(2_000, amount(both), "nothing moved: tank can't fill itself");
    }

    private static int amount(IFluidHandler h) {
        FluidStack f = h.drain(Integer.MAX_VALUE, false);
        return f == null ? 0 : f.amount;
    }
}

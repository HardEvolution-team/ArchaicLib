package com.electrifiedded.archaiclib.haev.api.transport;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nonnull;
import java.util.List;

/**
 * The item-pipe network manager. One transfer per grid action moves a bounded batch of items from
 * the grid's source inventories into its sink inventories, simulate-first so an item is never
 * duplicated or lost (checklist #16), with a rotating sink order so the last sink isn't perpetually
 * starved (checklist #14). The base rate (one batch per {@link #INTERVAL} ticks) is the pipe's
 * "slow" throughput without any physical item-in-transit to track (checklist #17, #18).
 */
public final class ItemTransportManager extends AbstractTransportManager<IItemHandler> {

    public static final ItemTransportManager INSTANCE = new ItemTransportManager();

    /** Max items moved out of a single source slot per grid action. */
    private static final int BATCH = 16;

    private ItemTransportManager() {}

    @Override
    protected Capability<IItemHandler> capability() {
        return CapabilityItemHandler.ITEM_HANDLER_CAPABILITY;
    }

    @Override
    protected boolean hasContent(@Nonnull IItemHandler h) {
        for (int i = 0; i < h.getSlots(); i++) {
            if (!h.getStackInSlot(i).isEmpty()) return true;
        }
        return false;
    }

    @Override
    protected boolean canExtract(@Nonnull IItemHandler h) {
        return h.getSlots() > 0; // extractability is probed per-slot during the move
    }

    @Override
    protected boolean canInsert(@Nonnull IItemHandler h) {
        return h.getSlots() > 0;
    }

    @Override
    protected void moveOnce(@Nonnull List<Endpoint<IItemHandler>> sources,
                            @Nonnull List<Endpoint<IItemHandler>> sinks, int roundRobin) {
        moveItems(sources, sinks, roundRobin);
    }

    /**
     * Pure transfer logic, extracted so it can be unit-tested with in-memory handlers (no World).
     * Extracts up to {@link #BATCH} from each source slot and routes it to the sinks, skipping a
     * sink that is the same block as the source (self-insertion). Simulate-first on both ends.
     */
    public static void moveItems(@Nonnull List<Endpoint<IItemHandler>> sources,
                                 @Nonnull List<Endpoint<IItemHandler>> sinks, int roundRobin) {
        int sinkCount = sinks.size();
        if (sinkCount == 0) return;

        for (Endpoint<IItemHandler> source : sources) {
            IItemHandler from = source.handler();
            for (int slot = 0; slot < from.getSlots(); slot++) {
                // Batch budget for this slot this action: what's available, capped at BATCH.
                ItemStack simExtract = from.extractItem(slot, BATCH, true);
                if (simExtract.isEmpty()) continue;
                int budget = simExtract.getCount();

                // Try sinks in a rotated order for fairness (checklist #14).
                for (int i = 0; i < sinkCount && budget > 0; i++) {
                    Endpoint<IItemHandler> sink = sinks.get((i + roundRobin) % sinkCount);
                    if (sink.pos().equals(source.pos())) continue; // don't feed a machine into itself

                    // Probe how much of the current budget this sink would take.
                    ItemStack offer = from.extractItem(slot, budget, true);
                    if (offer.isEmpty()) break;
                    ItemStack leftover = ItemHandlerHelper.insertItem(sink.handler(), offer, true);
                    int insertable = offer.getCount() - leftover.getCount();
                    if (insertable <= 0) continue;

                    // Commit: pull exactly what fit, then insert it for real.
                    ItemStack pulled = from.extractItem(slot, insertable, false);
                    if (pulled.isEmpty()) continue;
                    ItemStack overflow = ItemHandlerHelper.insertItem(sink.handler(), pulled, false);
                    if (!overflow.isEmpty()) {
                        // Sink changed between simulate and commit — put the overflow back.
                        ItemHandlerHelper.insertItem(from, overflow, false);
                    }
                    budget -= (pulled.getCount() - overflow.getCount());
                }
            }
        }
    }
}

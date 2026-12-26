package com.electrifiedded.archaiclib.haev.api.transport;

import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;

import javax.annotation.Nonnull;
import java.util.List;

/**
 * The fluid-pipe network manager. One transfer per grid action drains a bounded batch from the
 * grid's source tanks and fills it into its sink tanks, simulate-first ({@code drain}/{@code fill}
 * with {@code doDrain=false}/{@code doFill=false} then commit the min) so fluid is conserved
 * (checklist #16), with a rotating sink order for fairness (checklist #14). Base rate is one batch
 * per {@link #INTERVAL} ticks (checklist #18).
 */
public final class FluidTransportManager extends AbstractTransportManager<IFluidHandler> {

    public static final FluidTransportManager INSTANCE = new FluidTransportManager();

    /** Max millibuckets drained from a single source per grid action. */
    private static final int BATCH = 1000;

    private FluidTransportManager() {}

    @Override
    protected Capability<IFluidHandler> capability() {
        return CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY;
    }

    @Override
    protected boolean hasContent(@Nonnull IFluidHandler h) {
        FluidStack drained = h.drain(BATCH, false);
        return drained != null && drained.amount > 0;
    }

    @Override
    protected boolean canExtract(@Nonnull IFluidHandler h) {
        IFluidTankProperties[] props = h.getTankProperties();
        if (props == null) return false;
        for (IFluidTankProperties p : props) if (p.canDrain()) return true;
        return false;
    }

    @Override
    protected boolean canInsert(@Nonnull IFluidHandler h) {
        IFluidTankProperties[] props = h.getTankProperties();
        if (props == null) return false;
        for (IFluidTankProperties p : props) if (p.canFill()) return true;
        return false;
    }

    @Override
    protected void moveOnce(@Nonnull List<Endpoint<IFluidHandler>> sources,
                            @Nonnull List<Endpoint<IFluidHandler>> sinks, int roundRobin) {
        moveFluid(sources, sinks, roundRobin);
    }

    /**
     * Pure transfer logic, extracted so it can be unit-tested with in-memory tanks (no World).
     * Drains up to {@link #BATCH} from each source and routes it to the sinks, skipping a sink that
     * is the same block as the source. Simulate-first on both ends.
     */
    public static void moveFluid(@Nonnull List<Endpoint<IFluidHandler>> sources,
                                 @Nonnull List<Endpoint<IFluidHandler>> sinks, int roundRobin) {
        int sinkCount = sinks.size();
        if (sinkCount == 0) return;

        for (Endpoint<IFluidHandler> source : sources) {
            IFluidHandler from = source.handler();
            int budget = BATCH;

            for (int i = 0; i < sinkCount && budget > 0; i++) {
                Endpoint<IFluidHandler> sink = sinks.get((i + roundRobin) % sinkCount);
                if (sink.pos().equals(source.pos())) continue; // don't feed a tank into itself

                // What could we pull this round, within budget?
                FluidStack simDrain = from.drain(budget, false);
                if (simDrain == null || simDrain.amount <= 0) break;

                // How much of that would this sink accept?
                int fillable = sink.handler().fill(simDrain, false);
                if (fillable <= 0) continue;

                // Commit exactly the mutually-agreed amount.
                FluidStack toMove = new FluidStack(simDrain, fillable);
                FluidStack actuallyDrained = from.drain(toMove, true);
                if (actuallyDrained == null || actuallyDrained.amount <= 0) continue;
                int filled = sink.handler().fill(actuallyDrained, true);
                budget -= filled;

                // If the sink took less than we drained (state changed), the lost remainder is
                // negligible-safe only if we never over-drain: fill==drain by construction here
                // because we drained exactly `fillable`. Any shortfall means the sink shrank; push
                // the unfilled part back to the source to stay conserving.
                if (filled < actuallyDrained.amount) {
                    FluidStack back = new FluidStack(actuallyDrained, actuallyDrained.amount - filled);
                    from.fill(back, true);
                }
            }
        }
    }
}

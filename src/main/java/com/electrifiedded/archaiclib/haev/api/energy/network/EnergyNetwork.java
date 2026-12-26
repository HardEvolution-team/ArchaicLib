package com.electrifiedded.archaiclib.haev.api.energy.network;

import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyTransfer;
import com.electrifiedded.archaiclib.haev.api.energy.IHellYeahEnergyStorage;

import javax.annotation.Nonnull;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * One connected grid of {@link IEnergyConnectable} nodes. Built and driven by {@link
 * EnergyNetworkManager}; a network is just the set of nodes in one connected component plus the
 * per-tick distribution logic.
 *
 * <p><b>Distribution</b> runs once per server tick: it pulls from producers/buffers and pushes to
 * consumers/buffers. When supply can't meet demand, the available energy is split <em>fairly</em>
 * (proportional to each sink's demand) so no single machine starves while another hoards — a
 * brownout dims every consumer equally. Every actual transfer goes through
 * {@link EnergyTransfer#move} which commits only the mutually-agreed amount, so energy is never
 * created or destroyed, even at arbitrary precision or against {@link Energy#MAX} buffers.
 */
public final class EnergyNetwork {

    private static final MathContext MC = new MathContext(100, RoundingMode.HALF_UP);

    private final List<IEnergyConnectable> nodes = new ArrayList<>();
    // Rotates each tick so the round-robin fallback doesn't always favour the same node.
    private int rotation;

    public void addNode(@Nonnull IEnergyConnectable node) {
        if (!nodes.contains(node)) nodes.add(node);
    }

    public List<IEnergyConnectable> nodes() {
        return nodes;
    }

    public int size() {
        return nodes.size();
    }

    /** One distribution pass. Safe to call every server tick. */
    public void distribute() {
        List<IHellYeahEnergyStorage> sources = new ArrayList<>();
        List<IHellYeahEnergyStorage> sinks = new ArrayList<>();

        for (IEnergyConnectable node : nodes) {
            IEnergyConnectable.Role role = node.getEnergyRole();
            if (role == IEnergyConnectable.Role.CONDUIT) continue;
            IHellYeahEnergyStorage store = node.getEnergyStorage(null);
            if (store == null) continue;

            boolean canGive = role != IEnergyConnectable.Role.SINK && store.canExtract();
            boolean canTake = role != IEnergyConnectable.Role.SOURCE && store.canReceive();
            if (canGive && store.extract(Energy.MAX, true).isPositive()) sources.add(store);
            if (canTake && store.receive(Energy.MAX, true).isPositive()) sinks.add(store);
        }

        if (sources.isEmpty() || sinks.isEmpty()) return;

        Energy totalSupply = sumSimulated(sources, true);
        Energy totalDemand = sumSimulated(sinks, false);
        if (!totalSupply.isPositive() || !totalDemand.isPositive()) return;

        Energy transfer = totalSupply.min(totalDemand);

        // Rotate the sink order so leftover rounding remainder doesn't always land on node 0.
        rotate(sinks);

        if (transfer.isUnbounded() || totalDemand.isUnbounded()) {
            // Unbounded case: can't compute a proportional split; fill greedily instead.
            fillGreedily(sources, sinks, transfer);
        } else {
            // Proportional split: each sink's fair share of the (possibly scarce) supply.
            BigDecimal ratio = transfer.toBigDecimal().divide(totalDemand.toBigDecimal(), MC);
            for (IHellYeahEnergyStorage sink : sinks) {
                Energy demand = sink.receive(Energy.MAX, true);
                if (!demand.isPositive()) continue;
                Energy target = demand.isUnbounded()
                        ? Energy.MAX
                        : Energy.of(demand.toBigDecimal().multiply(ratio, MC));
                pullInto(sources, sink, target);
            }
            // A second greedy sweep hands out any energy left over from rounding-down.
            fillGreedily(sources, sinks, Energy.MAX);
        }
    }

    // --- helpers ---

    private static Energy sumSimulated(List<IHellYeahEnergyStorage> list, boolean extract) {
        Energy sum = Energy.ZERO;
        for (IHellYeahEnergyStorage s : list) {
            sum = sum.add(extract ? s.extract(Energy.MAX, true) : s.receive(Energy.MAX, true));
        }
        return sum;
    }

    /** Pull up to {@code target} into one sink, drawing from the sources in order. */
    private static void pullInto(List<IHellYeahEnergyStorage> sources,
                                 IHellYeahEnergyStorage sink, Energy target) {
        Energy remaining = target;
        for (IHellYeahEnergyStorage src : sources) {
            if (!remaining.isPositive()) break;
            Energy moved = EnergyTransfer.move(src, sink, remaining);
            remaining = remaining.subtract(moved);
        }
    }

    /** Fill every sink as much as the sources allow, in order — used for the unbounded/leftover case. */
    private static void fillGreedily(List<IHellYeahEnergyStorage> sources,
                                     List<IHellYeahEnergyStorage> sinks, Energy cap) {
        for (IHellYeahEnergyStorage sink : sinks) {
            pullInto(sources, sink, cap);
        }
    }

    private void rotate(List<IHellYeahEnergyStorage> list) {
        int n = list.size();
        if (n <= 1) return;
        rotation = (rotation + 1) % n;
        java.util.Collections.rotate(list, rotation);
    }
}

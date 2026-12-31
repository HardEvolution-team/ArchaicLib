package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.api.FluxMode;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.tile.IEnergyAcceptor;
import ic2.api.energy.tile.IEnergyEmitter;
import ic2.api.energy.tile.IEnergySink;
import ic2.api.energy.tile.IEnergySource;
import ic2.api.energy.tile.IEnergyTile;
import ic2.api.energy.tile.IMultiEnergySource;
import net.minecraft.util.EnumFacing;

/** Calls on IC2's grid API shared by the cable router, the source dispatcher and the block ports. */
public final class IC2Sinks {
    private IC2Sinks() {}

    /** Neutral ends for {@code acceptsEnergyFrom}/{@code emitsEnergyTo}: many tiles crash on {@code null}. */
    private static final IEnergyEmitter ANY_EMITTER = (receiver, side) -> true;
    private static final IEnergyAcceptor ANY_ACCEPTOR = (emitter, side) -> true;

    public static boolean accepts(IEnergyTile tile, EnumFacing side) {
        return tile instanceof IEnergyAcceptor a && a.acceptsEnergyFrom(ANY_EMITTER, side);
    }

    public static boolean emits(IEnergyTile tile, EnumFacing side) {
        return tile instanceof IEnergyEmitter e && e.emitsEnergyTo(ANY_ACCEPTOR, side);
    }

    /** Offers energy that did not come from the grid. It is never sent above the sink's own voltage. */
    public static long inject(IEnergySink sink, EnumFacing side, long amount, boolean simulate, boolean whole) {
        amount = Math.min(amount, FluxMath.quantaLong(sink.getDemandedEnergy()));
        if (FluxMode.current().tiered())
            amount = Math.min(amount, FluxMath.quantaLong(EnergyNet.instance.getPowerFromTier(sink.getSinkTier())));
        if (whole) amount -= amount % FluxUnit.QUANTA_PER_HYEU;
        if (amount <= 0) return 0;
        if (simulate) return amount;
        double eu = FluxMath.hyeu(amount);
        // IC2 passes the packet's direction of travel here, not the face it enters through.
        double rejected = sink.injectEnergy(side == null ? EnumFacing.DOWN : side.getOpposite(), eu, EnergyNet.instance.getTierFromPower(eu));
        return rejected > 0 ? Math.max(0, amount - (long) Math.ceil(rejected * FluxUnit.QUANTA_PER_HYEU)) : amount;
    }

    /** Packets per tick, by the rules of IC2's own calculator. */
    public static int packets(IEnergySource source) {
        return source instanceof IMultiEnergySource multi && multi.sendMultipleEnergyPackets() ? multi.getMultipleEnergyPacketAmount() : 1;
    }
}

package com.electrifiedded.archaiclib.flux.core;

import com.electrifiedded.archaiclib.flux.api.FluxMode;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.api.FluxUtil;
import com.electrifiedded.archaiclib.flux.api.IFluxStorage;
import com.electrifiedded.archaiclib.flux.api.RfConnection;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

/** Hands energy to a block outside IC2's grid, whatever energy API it speaks. */
final class Delivery {
    private Delivery() {}

    /**
     * @param whole         move whole HYEU only, for senders that count in {@code int} FE
     * @param unknownSender the sender did not say who it is; blocks that also emit are skipped, since the
     *                      packet may be their own
     */
    static long send(TileEntity tile, EnumFacing side, long amount, int tier, long packets,
                     boolean simulate, boolean whole, boolean unknownSender) {
        IFluxStorage port = FluxLookup.get(tile, side);
        if (port != null) {
            if (!port.canReceive() || unknownSender && port.canExtract()) return 0;
            amount = FluxUtil.tieredLimit(FluxMode.current(), tier, packets, port, amount, simulate);
            if (whole) {
                amount = floor(port.receiveFlux(floor(amount), true));
                return simulate || amount <= 0 ? amount : floor(port.receiveFlux(amount, false));
            }
            return amount <= 0 ? 0 : port.receiveFlux(amount, simulate);
        }
        if (tile instanceof RfConnection.Receiver rf && rf.canConnectEnergy(side))
            return FluxUnit.HYEU.toQuanta(rf.receiveEnergy(side, FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(amount)), simulate));
        return 0;
    }

    private static long floor(long quanta) { return quanta - quanta % FluxUnit.QUANTA_PER_HYEU; }
}

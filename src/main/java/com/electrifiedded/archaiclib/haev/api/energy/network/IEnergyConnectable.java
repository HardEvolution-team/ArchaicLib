package com.electrifiedded.archaiclib.haev.api.energy.network;

import com.electrifiedded.archaiclib.haev.api.energy.IHellYeahEnergyStorage;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nullable;

/**
 * Implemented by a tile that participates in a HellYeah {@link EnergyNetwork}. The manager uses
 * this to walk connectivity (which neighbours are on the same grid) and to reach the tile's
 * underlying {@link IHellYeahEnergyStorage} for distribution.
 *
 * <p>Roles let the network know how to treat a node during distribution:
 * <ul>
 *   <li>{@link Role#SOURCE} — a producer; the network pulls energy out of it.</li>
 *   <li>{@link Role#SINK} — a consumer; the network pushes energy into it.</li>
 *   <li>{@link Role#STORAGE} — a buffer; the network both pulls (when demand exceeds supply)
 *       and pushes (when supply exceeds demand). This is the default.</li>
 *   <li>{@link Role#CONDUIT} — a cable/wire; carries no energy of its own, only connects
 *       neighbours. Its {@link #getEnergyStorage(EnumFacing)} may be {@code null}.</li>
 * </ul>
 */
public interface IEnergyConnectable {

    enum Role { SOURCE, SINK, STORAGE, CONDUIT }

    /** How the network treats this node. */
    default Role getEnergyRole() {
        return Role.STORAGE;
    }

    /**
     * Whether this node connects to a neighbour on the given side (i.e. energy may flow through
     * that face). Conduits typically connect on all sides; machines may connect on specific faces.
     */
    default boolean connectsEnergy(EnumFacing side) {
        return true;
    }

    /**
     * The storage backing this node on the given side, or {@code null} for pure conduits (which
     * hold no energy). Side is {@code null} for a side-agnostic query.
     */
    @Nullable
    IHellYeahEnergyStorage getEnergyStorage(@Nullable EnumFacing side);
}

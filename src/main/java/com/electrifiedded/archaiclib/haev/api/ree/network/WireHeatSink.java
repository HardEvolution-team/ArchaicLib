package com.electrifiedded.archaiclib.haev.api.ree.network;

import net.minecraft.world.World;

import java.util.List;

/**
 * The injection seam by which per-segment wire heating reaches the world — the exact analogue of
 * {@code MagneticEffectsSink} for the magnetics layer. After each solve the manager computes every
 * copper edge's current and hands it here; a glue implementation (registered once at mod init)
 * integrates segment temperatures, runs staged visual feedback, and melts segments that reach their
 * material's melting point. Keeping this an interface lets {@code api.ree} stay unit-testable.
 */
public interface WireHeatSink {

    /** A no-op sink (unit tests, or a server with no world effects wired). */
    WireHeatSink NONE = new WireHeatSink() {
        @Override public void apply(World world, List<CircuitAssembler.ConductorEdge> edges,
                                    double[] edgeCurrentsA) {}
        @Override public double temperatureOf(World world, long cellKey) {
            return WireThermal.AMBIENT_C;
        }
    };

    /**
     * Apply one solve's dissipation to the world. Each edge carries {@code I²R} watts; the
     * implementation attributes heat to its endpoint cells (half each), integrates their stored
     * temperatures over the solve interval ({@code WireThermal.nextTemperature}), plays staged
     * particles by {@code WireThermal.stageOf}, and removes molten segments — which must route
     * through the same edit path as a player breaking wire so the grid rebuilds as independent
     * islands next tick.
     *
     * @param world          the grid's world (server side)
     * @param edges          the copper edges solved this tick (cell-key endpoints + ohms)
     * @param edgeCurrentsA  current through each edge, amperes (parallel to {@code edges})
     */
    void apply(World world, List<CircuitAssembler.ConductorEdge> edges, double[] edgeCurrentsA);

    /**
     * The current temperature (°C) of the segment at {@code cellKey}, for persistence-aware reads.
     * Defaults to ambient until any heat has been accumulated.
     */
    default double temperatureOf(World world, long cellKey) { return WireThermal.AMBIENT_C; }
}

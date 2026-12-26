package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import net.minecraft.world.World;

/**
 * The injection seam by which the pure magnetics core reaches the world. The network manager solves
 * each grid's magnetics and hands the result here; a glue implementation (registered once at mod
 * init, like the wire rebuild/sync sinks) turns it into heat, melting, and item attraction. Keeping
 * this an interface lets {@code api.ree.magnetics} stay free of any World/effect imports and stay
 * unit-testable — exactly how {@code ReeWireManager} injects its sync/rebuild callbacks.
 */
public interface MagneticEffectsSink {

    /** A no-op sink (server with no world effects wired, or a unit test). */
    MagneticEffectsSink NONE = new MagneticEffectsSink() {
        public void apply(World world, MagneticSolution solution) {}
        public double coreTemperature(World world, long cellKey) { return 20.0; }
    };

    /**
     * Apply one grid's solved magnetics to the world: heat each core by its loss power, melt cores
     * that reach iron's melting point, and pull nearby iron-like items toward energized cores.
     *
     * @param world    the grid's world (server side)
     * @param solution the per-core flux/loss/force operating point
     */
    void apply(World world, MagneticSolution solution);

    /**
     * The current temperature (°C) of the core containing {@code cellKey}, so the manager can fade
     * permeability out toward the Curie point when re-deriving inductance/field. Defaults to room
     * temperature until the sink has accumulated any heat.
     */
    default double coreTemperature(World world, long cellKey) { return 20.0; }
}

package com.electrifiedded.archaiclib.haev.api.multiblock;

/**
 * Role of an IO port symbol inside a multiblock pattern.
 *
 * <p>Ports are ordinary structure cells whose symbol was flagged with a role so the
 * controller can collect their positions/tile-entities into typed buckets after the
 * structure forms (see {@link MultiblockControllerBase#getPorts(PortRole)}).
 *
 * <p>{@link #NONE} is the default for plain structural cells that are not ports.
 */
public enum PortRole {
    NONE,
    ITEM_INPUT,
    ITEM_OUTPUT,
    FLUID_INPUT,
    FLUID_OUTPUT,
    ENERGY_INPUT,
    ENERGY_OUTPUT,
    MAINTENANCE;

    public boolean isPort() {
        return this != NONE;
    }
}

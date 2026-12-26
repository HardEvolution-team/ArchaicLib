package com.electrifiedded.archaiclib.haev.climate;

/**
 * Implemented by armor items that declare their own clothing physics (e.g. a warm coat), so they
 * do not need an entry in the config's armor-material table.
 */
public interface IClothing {

    /** Insulation of this piece, clo. */
    double clo();

    /** Share of the wind that passes through (1 = blocks nothing). */
    double windFactor();
}

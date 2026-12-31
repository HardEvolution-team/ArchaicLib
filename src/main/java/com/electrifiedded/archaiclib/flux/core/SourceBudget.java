package com.electrifiedded.archaiclib.flux.core;

/**
 * Shares one grid source between IC2's grid and the non-IC2 blocks served by {@link IC2Output}, so that
 * together they never take more than the source may emit in a tick.
 *
 * <p>Whoever is served first could take everything, so they take turns. On the grid's turn the neighbours get
 * what the grid left over, one tick later. While the grid takes nothing it is only given a turn now and then.</p>
 */
public final class SourceBudget {
    private static final int TAKE_TURNS = 2, GRID_IDLE = 16;

    private volatile double left = Double.POSITIVE_INFINITY;
    private volatile boolean asked;
    private double offered = -1; // what the grid was given on its turn; negative: it was not the grid's turn
    private int untilGrid = 1;

    /**
     * Starts a new tick and settles the last one.
     *
     * @param unused what is left of the grid's offer, valid only if it was asked at all
     * @return energy still owed to the neighbours from the grid's turn
     */
    double settle(double unused) {
        left = Double.POSITIVE_INFINITY;
        if (offered < 0) return 0;
        double rest = asked ? Math.max(0, Math.min(unused, offered)) : offered;
        untilGrid = rest < offered ? TAKE_TURNS : GRID_IDLE;
        offered = -1;
        return rest;
    }

    /** @return true if the grid goes first this tick; the neighbours then wait for {@link #settle} */
    boolean gridFirst(double limit) {
        if (--untilGrid > 0) return false;
        offered = limit;
        asked = false;
        return true;
    }

    /** The neighbours went first and left this much to the grid. */
    void leave(double left) { this.left = left; }

    /** Called by the patched {@code Tile.setSourceData}, possibly on a grid worker thread. */
    public double clip(double offer) {
        asked = true;
        return Math.min(offer, left);
    }

    /** Injected into {@code ic2.core.energy.grid.Tile}. */
    public interface Holder {
        SourceBudget uf$budget();
    }
}

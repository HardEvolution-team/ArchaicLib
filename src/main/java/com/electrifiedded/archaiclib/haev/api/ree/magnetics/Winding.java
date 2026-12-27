package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

/**
 * A winding: a conductor run that electrically encircles a {@link MagneticCore}, reduced to what the
 * circuit needs — how many times it wraps ({@code turns}, from the winding number), its two endpoint
 * cells, and its own copper resistance. Purely geometric/electrical, World-free.
 *
 * <p>{@code turns} is signed: the sign is the wrap handedness (right- vs left-handed around the core
 * axis), which sets coupled windings' relative polarity — same-way coils add, opposite subtract, like
 * a transformer's dot convention. {@code keyA}/{@code keyB} are the {@link
 * com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler#cellKey global-cell keys} of the run's two
 * ends; the network manager resolves those to circuit nodes after the circuit is assembled, then adds
 * the winding as a single series {@code R + jωL} branch between them. The coil's interior cells are
 * excluded from the copper circuit (see {@link MagneticModel#interiorCells()}) so the branch isn't
 * shorted by a parallel resistor chain.
 *
 * @param coreId          index of the {@link MagneticCore} this winding links, -1 for a coil without iron
 * @param turns           signed number of turns N (winding number; may be fractional)
 * @param keyA            global-cell key of one end of the conductor run
 * @param keyB            global-cell key of the other end
 * @param resistanceOhms  the coil's copper resistance (voxel count × per-voxel resistance)
 */
public record Winding(int coreId, double turns, long keyA, long keyB, double resistanceOhms, Shape shape) {

    public Winding(int coreId, double turns, long keyA, long keyB, double resistanceOhms) {
        this(coreId, turns, keyA, keyB, resistanceOhms, null);
    }

    /**
     * Where the coil is and how its flux runs, in metres and world coordinates. {@code areaM2} and
     * {@code pathM} belong to the flux path (the iron if there is any), {@code airHenries} is the
     * inductance without iron, {@code wire} the course of the wire, {@code closed}: the iron leads the
     * flux from one end of the coil back to the other.
     */
    public record Shape(double[] centre, double[] dir, double radiusM, double lengthM, double areaM2,
                        double pathM, double airHenries, double[][] wire, double[][] course, boolean closed) {
        Shape withClosed(boolean c) { return new Shape(centre, dir, radiusM, lengthM, areaM2, pathM, airHenries, wire, course, c); }
    }
}

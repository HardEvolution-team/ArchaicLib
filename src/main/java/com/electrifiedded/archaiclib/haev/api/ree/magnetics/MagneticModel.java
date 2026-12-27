package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import java.util.List;
import java.util.Set;

/**
 * The magnetic picture of one grid: every {@link MagneticCore} and every {@link Winding} the
 * {@link MagneticAssembler} found from the wire geometry. Purely data.
 *
 * <p>The manager uses this to reshape the copper circuit before solving: {@link #interiorCells()} are
 * the coil-interior conductor cells that must be <em>excluded</em> from the copper circuit (so each
 * coil presents as a single lumped series {@code R + jωL} branch between its endpoints, not a
 * resistor chain in parallel with the reactance). {@code windings} carry the turns and endpoints; the
 * self-inductance is derived by the manager at the core's current temperature, not baked in here.
 */
public record MagneticModel(List<MagneticCore> cores, List<Winding> windings, Set<Long> interiorCells,
                            double[][] coupling) {

    public MagneticModel(List<MagneticCore> cores, List<Winding> windings, Set<Long> interiorCells) {
        this(cores, windings, interiorCells, new double[windings.size()][windings.size()]);
    }


    public boolean hasCore() { return !cores.isEmpty(); }

    /** Whether any winding actually links a core (so there's inductance/coupling to solve). */
    public boolean hasWinding() { return !windings.isEmpty(); }

    public static MagneticModel empty() {
        return new MagneticModel(List.of(), List.of(), Set.of());
    }
}

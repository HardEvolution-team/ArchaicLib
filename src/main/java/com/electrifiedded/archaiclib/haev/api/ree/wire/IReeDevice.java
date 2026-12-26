package com.electrifiedded.archaiclib.haev.api.ree.wire;

import com.electrifiedded.archaiclib.haev.api.ree.CurrentType;
import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;

import java.util.List;
import java.util.Map;

/**
 * A machine that participates in a Realistic Energy Engine circuit: a generator, the diode bridge,
 * a load. It hosts socket {@link WireVoxel}s (so it's an {@link IWireHost}) — the red/black terminal
 * pixels players wire into — and it contributes {@link com.electrifiedded.archaiclib.haev.api.ree.circuit.Component
 * Component}s to the assembled {@link Circuit}.
 *
 * <p>A device declares named {@link Terminal}s, each anchored at one of its socket voxels. The
 * network manager fuses voxels into electrical nodes (union-find over same-polarity adjacency),
 * resolves each terminal to a circuit node index, then calls {@link #stamp} so the device can add
 * its components between those nodes. After solving, {@link #onSolved} hands back the operating
 * point so the device can display voltage/current/power and act on it.
 */
public interface IReeDevice extends IWireHost {

    /** A named connection point: the socket voxel it sits on, and its rail polarity. */
    record Terminal(String name, Polarity polarity, WireVoxel socket) {}

    /**
     * What kind of power is flowing through the grid this tick: the waveform ({@link CurrentType}),
     * its frequency in Hz (0 for DC), and the duty cycle (0..1, for pulsed DC; 1 otherwise). Sourced
     * from the driving generator and handed to every device's {@link #onSolved} so a load/meter can
     * report "AC 50 Hz" / "Pulsed DC 30 Hz 40%" / "DC", not just the magnitude.
     */
    record Drive(CurrentType type, double frequencyHz, double dutyCycle) {
        public static final Drive DC = new Drive(CurrentType.DC, 0, 1);
        /** Whether this drive actually energizes as something other than plain DC (a real source). */
        public boolean isSourceLike() { return type != CurrentType.DC || frequencyHz > 0; }
    }

    /** This device's terminals. A source/load has two (+/−); the diode bridge has four. */
    List<Terminal> terminals();

    /**
     * The block position the terminal's socket voxel lives in. Defaults to {@link #wirePos()}; a
     * device whose pins span several blocks (a pixel part lying across a block seam) overrides it.
     */
    default net.minecraft.util.math.BlockPos terminalPos(Terminal terminal) { return wirePos(); }

    /**
     * The frequency this device wants the network solved at, in Hz: an AC source returns its
     * frequency, everything else returns 0 (DC). The manager solves each network at the highest
     * drive frequency any of its devices requests (0 ⇒ a DC solve with diode iteration).
     */
    default double driveFrequency() { return 0; }

    /**
     * The waveform this device drives onto the grid, for <em>display</em> (not the solve): a source
     * returns its configured type/frequency/duty, everything else returns {@link Drive#DC}. The
     * manager picks the strongest source's drive and forwards it to every device's {@link #onSolved}.
     */
    default Drive drive() { return Drive.DC; }

    /**
     * Contribute components to the circuit. {@code terminalNodes} maps each of this device's
     * terminal names to its resolved circuit node index (ground is 0). A source stamps a
     * {@link com.electrifiedded.archaiclib.haev.api.ree.circuit.Component.VoltageSource}; a load a
     * {@link com.electrifiedded.archaiclib.haev.api.ree.circuit.Component.Resistor}; the bridge its four diodes.
     */
    void stamp(Circuit circuit, Map<String, Integer> terminalNodes);

    /** Called after the solve with the result and this device's resolved terminal node indices. */
    default void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes) {}

    /**
     * Called after the solve with the result, this device's terminal node indices, <em>and</em> the
     * grid's {@link Drive} (waveform/frequency). Defaults to the 2-arg form so existing devices keep
     * working; override this to also show what kind of current is flowing. The manager calls this one.
     */
    default void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes, Drive drive) {
        onSolved(solution, terminalNodes);
    }
}

package com.electrifiedded.archaiclib.haev.api.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;

import java.util.List;
import java.util.Map;

/**
 * A kind of pixel part — "resistor", "LED", "battery". Parts are their own object type: not blocks,
 * not entities, but world data (like pixel wire) with their own placement, rendering, picking, GUI
 * and circuit behaviour. A definition is stateless; all per-part state lives in {@link PartInstance}.
 *
 * <p><b>Geometry.</b> Authored in the local frame of {@link PartGeometry}. {@link #pins()} are the
 * metal contacts: each becomes an ordinary conductor voxel in the wire store, so ANY wire — painted
 * pixel, spool strand, router run — joins a part exactly the way it joins another wire. Pins must not
 * touch each other (they would short). {@link #bodyCells()} are the insulated body: reserved, no wire
 * may pass through them.
 *
 * <p><b>Physics.</b> {@link #stamp} contributes real components between the pin nodes (with any
 * internal nodes it needs); {@link #onSolved} reads the true RMS/mean values back, updates readouts
 * and persistent state (capacitor charge, battery charge) and reports dissipated power. The framework
 * integrates the body temperature from that power with the part's thermal resistance/capacity and
 * destroys the part when it passes {@link #failTemperature} — the way real parts die.
 */
public abstract class PartDefinition {

    /** A metal contact: its name (terminal name in the circuit), local cell, and optional rail. */
    public record Pin(String name, int[] cell, Polarity polarity) {
        public Pin(String name, int x, int y, int z) { this(name, new int[]{x, y, z}, null); }
        public Pin(String name, int x, int y, int z, Polarity polarity) { this(name, new int[]{x, y, z}, polarity); }
    }

    private final String id;
    private final String displayName;

    protected PartDefinition(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public final String id() { return id; }

    public final String displayName() { return displayName; }

    /** Metal contacts, in local cells at {@code z = 0} (the layer wires lie in). */
    public abstract List<Pin> pins();

    /** Insulated body cells (no wire may enter them). */
    public abstract List<int[]> bodyCells();

    public List<PartParam> params() { return List.of(); }

    /** Number of persistent state doubles (capacitor voltage, state of charge…). */
    public int stateSize() { return 0; }

    /** Initialize state of a freshly placed part (e.g. a new battery is full). */
    public void initState(PartInstance part) {}

    /** Stamp the part's components between its pin nodes. Not called for a part with no pins wired. */
    public abstract void stamp(PartInstance part, Circuit circuit, Map<String, Integer> pinNodes);

    /**
     * Read the solved window back. Must set {@link PartInstance#setReadout readouts} (volts, amps,
     * dissipated watts) and may update state/extras/glow. {@code seconds} is the real time the window
     * represents.
     */
    public abstract void onSolved(PartInstance part, Circuit.Solution solution,
                                  Map<String, Integer> pinNodes, double seconds);

    /** Body-to-ambient thermal resistance, K/W. */
    public abstract double thermalResistance(PartInstance part);

    /** Body heat capacity, J/K. */
    public abstract double thermalCapacity(PartInstance part);

    /** Body temperature at which the part is destroyed, °C. */
    public abstract double failTemperature(PartInstance part);

    /** Human description of how this part failed ("burned open", "vented", "shorted"…). */
    public String failureDescription(PartInstance part) { return "burned out"; }

    /** Server-side status note shown in the GUI (e.g. which sub-component failed), or null. */
    public String statusNote(PartInstance part) { return null; }

    /** Labels for up to {@link PartInstance#MAX_EXTRAS} extra readouts (e.g. "Charge"). */
    public String[] extraLabels() { return new String[0]; }

    /** Units of the extra readouts (parallel to {@link #extraLabels}). */
    public String[] extraUnits() { return new String[0]; }

    /** Whether right-clicking the part toggles it (a switch) instead of opening its GUI. */
    public boolean toggleOnUse() { return false; }

    /** What waveform this part drives onto the grid (a battery: DC). Display only. */
    public IReeDevice.Drive drive(PartInstance part) { return IReeDevice.Drive.DC; }

    /** The appearance for the current visual state. Called on the client every frame. */
    public abstract PartModel model(PartVisual visual);

    /** All local cells the part occupies (pins + body). */
    public final java.util.List<int[]> allCells() {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (Pin p : pins()) out.add(p.cell());
        out.addAll(bodyCells());
        return out;
    }
}

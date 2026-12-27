package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.ISyncedGuiHost;
import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.IFieldSensor;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.IronMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.wire.TileReeDeviceBase;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;

import java.util.List;
import java.util.Map;

/**
 * A magnetometer: wire it into a grid that has an iron core with a coil, and it reads out the magnetic
 * field the core carries — the strength in tesla, whether it's a DC or AC field, and (as a legibility
 * bonus) how close the field is to iron's saturation. Electrically it's inert: it stamps a very large
 * resistance across its sockets so it draws negligible current and never disturbs the circuit it's
 * measuring. The reading comes from {@link IFieldSensor#onFieldMeasured}, which the network manager
 * calls with the grid's peak core flux after each solve.
 */
public class TileReeMagnetometer extends TileReeDeviceBase implements ISyncedGuiHost, IFieldSensor {

    private static final WireVoxel PLUS_SOCKET = new WireVoxel(8, 10, 0, Polarity.POSITIVE);
    private static final WireVoxel MINUS_SOCKET = new WireVoxel(8, 5, 0, Polarity.NEGATIVE);

    /** A meter draws ~no current: a huge shunt resistance keeps it from loading the grid. */
    private static final double METER_OHMS = 1.0e7;

    private double fieldTesla;
    private double fieldFrequencyHz;
    private double coilCurrentAmps;
    private double coilTurns;
    private double coilLengthM;
    private double coreAreaM2;

    // Client-mirrored readout: field in units of 0.1 mT + frequency + measured current.
    private int clientFieldDeciMilliT, clientFreq, clientCurrentCentiA, clientRequiredCentiA;
    private int clientTurns, clientLengthMilliM, clientAreaMicroM2;

    public TileReeMagnetometer() {
        addVoxel(PLUS_SOCKET);
        addVoxel(MINUS_SOCKET);
    }

    // ------------------------------------------------------------------
    // IReeDevice — present in the grid, but electrically negligible
    // ------------------------------------------------------------------

    @Override
    public List<Terminal> terminals() {
        return List.of(new Terminal("+", Polarity.POSITIVE, PLUS_SOCKET),
                       new Terminal("-", Polarity.NEGATIVE, MINUS_SOCKET));
    }

    @Override
    public void stamp(Circuit circuit, Map<String, Integer> terminalNodes) {
        circuit.add(new Component.Resistor(terminalNodes.get("+"), terminalNodes.get("-"), METER_OHMS));
    }

    @Override
    public void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes, Drive drive) {
        // Reset each solve; onFieldMeasured overwrites this if the grid has an energized core (it runs
        // after this in the manager). A grid that lost its core thus falls back to zero, not a stale value.
        if (world != null && !world.isRemote) {
            // No coil in its own network: the field at its place, whoever makes it.
            double[] b = com.electrifiedded.archaiclib.haev.api.ree.network.ReeNetworkManager.INSTANCE.fieldAt(world,
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            fieldTesla = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
            fieldFrequencyHz = 0;
            coilCurrentAmps = 0;
            coilTurns = 0;
            coilLengthM = 0;
            coreAreaM2 = 0;
        }
    }

    // ------------------------------------------------------------------
    // IFieldSensor
    // ------------------------------------------------------------------

    @Override
    public void onFieldMeasured(double teslaPeak, double frequencyHz) {
        onFieldMeasured(teslaPeak, frequencyHz, 0, 0, 0, 0);
    }

    @Override
    public void onFieldMeasured(double teslaPeak, double frequencyHz, double currentAmps,
                                double turns, double lengthM, double areaM2) {
        if (world == null || world.isRemote) return;
        fieldTesla = teslaPeak;
        fieldFrequencyHz = frequencyHz;
        coilCurrentAmps = currentAmps;
        coilTurns = turns;
        coilLengthM = lengthM;
        coreAreaM2 = areaM2;
        markDirty();
    }

    public double fieldTesla() { return fieldTesla; }
    public double coilCurrentAmps() { return coilCurrentAmps; }

    private double displayCurrent() { return isServer() ? coilCurrentAmps : clientCurrentCentiA / 100.0; }
    private double requiredCurrentForIngot() {
        double turns = isServer() ? coilTurns : clientTurns;
        double length = isServer() ? coilLengthM : clientLengthMilliM / 1000.0;
        double area = isServer() ? coreAreaM2 : clientAreaMicroM2 / 1.0e6;
        if (turns <= 0 || length <= 0 || area <= 0) return 0;
        double requiredB = com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticItemMass.requiredPoleFluxTesla(
                com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticItemMass.INGOT_IRON_KG,
                area, 0.05, Math.sqrt(area / Math.PI));
        return com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticItemMass.requiredCurrentAmps(
                requiredB, turns, length, IronMaterial.MU_R);
    }

    // ------------------------------------------------------------------
    // GUI
    // ------------------------------------------------------------------

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.ree_magnetometer.name");
        b.label(8, 24, 0x0D47A1, this::fieldLine);
        b.label(8, 40, 0x404040, this::waveformLine);
        b.label(8, 56, 0xB8860B, this::saturationLine);
        b.label(8, 72, 0x5D4037, this::currentLine);
        b.label(8, 88, 0x6A1B9A, this::captureLine);
        b.playerInventory(playerInv);
    }

    private boolean isServer() { return world != null && !world.isRemote; }
    private double displayTesla() { return isServer() ? fieldTesla : clientFieldDeciMilliT / 1.0e4; }
    private double displayFreq()  { return isServer() ? fieldFrequencyHz : clientFreq; }

    /** Field in the largest sensible unit: µT / mT / T. */
    private String fieldLine() {
        double t = displayTesla();
        if (t <= 0) return "Field: — (no core)";
        if (t < 1e-3) return String.format("Field: %.1f µT", t * 1e6);
        if (t < 1.0)  return String.format("Field: %.2f mT", t * 1e3);
        return String.format("Field: %.3f T", t);
    }

    private String waveformLine() {
        if (displayTesla() <= 0) return "";
        double f = displayFreq();
        return f > 0 ? String.format("Type: AC  %.0f Hz (heats iron)", f) : "Type: DC (steady)";
    }

    private String saturationLine() {
        double t = displayTesla();
        if (t <= 0) return "";
        int pct = (int) Math.round(100 * Math.min(1.0, t / IronMaterial.B_SAT));
        return "Saturation: " + pct + "%";
    }

    private String currentLine() {
        double current = displayCurrent();
        return current > 0 ? String.format("Coil current: %.2f A", current) : "Coil current: —";
    }

    private String captureLine() {
        double required = requiredCurrentForIngot();
        if (required <= 0) return "Ingot capture: —";
        double current = displayCurrent();
        return String.format("Ingot capture: %.1f A (%s)", required, current >= required ? "active" : "insufficient");
    }

    // 0 field, 1 frequency, 2 measured current, 3 turns, 4 core length mm, 5 area µm²,
    // 6 calculated ingot-capture current.
    @Override public int getSyncFieldCount() { return 7; }
    @Override public int getSyncField(int id) {
        return switch (id) {
            case 0 -> clamp((int) Math.round(fieldTesla * 1e4));
            case 1 -> clamp((int) Math.round(fieldFrequencyHz));
            case 2 -> clamp((int) Math.round(coilCurrentAmps * 100));
            case 3 -> clamp((int) Math.round(coilTurns));
            case 4 -> clamp((int) Math.round(coilLengthM * 1000));
            case 5 -> clamp((int) Math.round(coreAreaM2 * 1.0e6));
            case 6 -> clamp((int) Math.round(requiredCurrentForIngot() * 100));
            default -> 0;
        };
    }
    @Override public void setSyncField(int id, int value) {
        switch (id) {
            case 0 -> clientFieldDeciMilliT = value;
            case 1 -> clientFreq = value;
            case 2 -> clientCurrentCentiA = value;
            case 3 -> clientTurns = value;
            case 4 -> clientLengthMilliM = value;
            case 5 -> clientAreaMicroM2 = value;
            case 6 -> clientRequiredCentiA = value;
        }
    }

    private static int clamp(int v) { return Math.max(0, Math.min(Short.MAX_VALUE, v)); }
}

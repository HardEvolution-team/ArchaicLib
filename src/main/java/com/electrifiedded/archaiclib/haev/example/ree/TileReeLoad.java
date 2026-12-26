package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.ISyncedGuiHost;
import com.electrifiedded.archaiclib.haev.api.ree.CurrentType;
import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.wire.TileReeDeviceBase;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.nbt.NBTTagCompound;

import java.util.List;
import java.util.Map;

/**
 * A simple resistive Realistic Energy Engine consumer: a fixed resistance across its +/− sockets.
 * After each solve it reports the voltage across it, the current through it, the real power it
 * dissipates, <em>and</em> what kind of current is flowing (DC / AC / pulsed DC, plus frequency) as
 * read from the driving generator — the "how much, and what kind, did this actually draw" readout.
 */
public class TileReeLoad extends TileReeDeviceBase implements ISyncedGuiHost {

    private static final WireVoxel PLUS_SOCKET = new WireVoxel(8, 10, 0, Polarity.POSITIVE);
    private static final WireVoxel MINUS_SOCKET = new WireVoxel(8, 5, 0, Polarity.NEGATIVE);

    private double resistanceOhms = 100.0;

    private double lastVoltage;
    private double lastCurrent;
    /** The waveform flowing through this load, from the grid's source (for the readout). */
    private Drive lastDrive = Drive.DC;

    // Client-mirrored readout.
    private int clientOhms, clientVoltage, clientCurrentCentiA, clientPowerW;
    private int clientDriveType, clientFreq;

    public TileReeLoad() {
        addVoxel(PLUS_SOCKET);
        addVoxel(MINUS_SOCKET);
    }

    @Override
    public List<Terminal> terminals() {
        return List.of(new Terminal("+", Polarity.POSITIVE, PLUS_SOCKET),
                       new Terminal("-", Polarity.NEGATIVE, MINUS_SOCKET));
    }

    @Override
    public void stamp(Circuit circuit, Map<String, Integer> terminalNodes) {
        circuit.add(new Component.Resistor(terminalNodes.get("+"), terminalNodes.get("-"), resistanceOhms));
    }

    @Override
    public void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes, Drive drive) {
        lastDrive = drive;
        if (world == null || world.isRemote || !solution.isValid()) {
            lastVoltage = lastCurrent = 0;
            return;
        }
        lastVoltage = solution.voltageAcross(terminalNodes.get("+"), terminalNodes.get("-"));
        lastCurrent = resistanceOhms > 0 ? lastVoltage / resistanceOhms : 0;
    }

    public double voltage() { return lastVoltage; }
    public double current() { return lastCurrent; }
    /** Real power dissipated, in watts ({@code V·I}). */
    public double power()   { return lastVoltage * lastCurrent; }

    public double resistance() { return resistanceOhms; }
    public void setResistance(double ohms) { this.resistanceOhms = Math.max(1e-3, ohms); markDirty(); }

    // ------------------------------------------------------------------
    // GUI (ISyncedGuiHost)
    // ------------------------------------------------------------------

    private static final int BTN_R_UP = 0, BTN_R_DOWN = 1;

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.ree_load.name");
        b.label(8, 24, 0x404040, () -> String.format("Resistance: %.0f Ω", displayOhms()));
        b.button(BTN_R_DOWN, 120, 22, 12, 12, null, 0, 0, null);
        b.button(BTN_R_UP, 134, 22, 12, 12, null, 0, 0, null);
        b.label(8, 46, 0x1B5E20, this::readoutLine);
        b.label(8, 60, 0x0D47A1, this::waveformLine);
        b.playerInventory(playerInv);
    }

    @Override
    public void onButton(int id, EntityPlayer player) {
        double step = resistanceOhms >= 100 ? 50 : 10;
        if (id == BTN_R_UP) setResistance(resistanceOhms + step);
        else if (id == BTN_R_DOWN) setResistance(resistanceOhms - step);
        else return;
        if (world != null) world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
    }

    private boolean isServer() { return world != null && !world.isRemote; }
    private double displayOhms() { return isServer() ? resistanceOhms : clientOhms; }

    private String readoutLine() {
        double v = isServer() ? lastVoltage : clientVoltage;
        double i = isServer() ? lastCurrent : clientCurrentCentiA / 100.0;
        double p = isServer() ? power()     : clientPowerW;
        return String.format("%.1f V  %.2f A  %.0f W", v, i, p);
    }

    /** The kind of current flowing through the load: "DC", "AC 50 Hz", "Pulsed DC 30 Hz". */
    private String waveformLine() {
        CurrentType type = isServer() ? lastDrive.type()
                : CurrentType.values()[Math.min(clientDriveType, CurrentType.values().length - 1)];
        double f = isServer() ? lastDrive.frequencyHz() : clientFreq;
        boolean powered = (isServer() ? lastCurrent : clientCurrentCentiA / 100.0) > 1e-4;
        if (!powered) return "Current: — (unpowered)";
        return switch (type) {
            case DC -> "Current: DC";
            case AC -> String.format("Current: AC  %.0f Hz", f);
            case PULSED_DC -> String.format("Current: Pulsed DC  %.0f Hz", f);
        };
    }

    // Fields: 0 ohms, 1 voltage, 2 current (centi-amps), 3 power (W), 4 drive type, 5 frequency (Hz).
    @Override public int getSyncFieldCount() { return 6; }
    @Override public int getSyncField(int id) {
        return switch (id) {
            case 0 -> clamp((int) Math.round(resistanceOhms));
            case 1 -> clamp((int) Math.round(lastVoltage));
            case 2 -> clamp((int) Math.round(lastCurrent * 100));
            case 3 -> clamp((int) Math.round(power()));
            case 4 -> lastDrive.type().ordinal();
            case 5 -> clamp((int) Math.round(lastDrive.frequencyHz()));
            default -> 0;
        };
    }
    @Override public void setSyncField(int id, int value) {
        switch (id) {
            case 0 -> clientOhms = value;
            case 1 -> clientVoltage = value;
            case 2 -> clientCurrentCentiA = value;
            case 3 -> clientPowerW = value;
            case 4 -> clientDriveType = value;
            case 5 -> clientFreq = value;
        }
    }

    private static int clamp(int v) { return Math.max(0, Math.min(Short.MAX_VALUE, v)); }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setDouble("Ohms", resistanceOhms);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        if (tag.hasKey("Ohms")) resistanceOhms = tag.getDouble("Ohms");
    }
}

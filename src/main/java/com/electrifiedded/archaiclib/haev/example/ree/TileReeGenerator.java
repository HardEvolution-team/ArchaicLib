package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.ISyncedGuiHost;
import com.electrifiedded.archaiclib.haev.api.ree.Complex;
import com.electrifiedded.archaiclib.haev.api.ree.CurrentType;
import com.electrifiedded.archaiclib.haev.api.ree.ElectricalSignal;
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
 * The first Realistic Energy Engine source: a configurable current generator. It drives a
 * {@link ElectricalSignal} onto its two socket terminals (+ red / − black) and reports the actual
 * delivered voltage/current/power read back from the solved circuit.
 *
 * <p>Configurable nameplate (persisted): {@link CurrentType} (DC / AC / pulsed DC), open-circuit
 * voltage, a series output resistance (so amperage is finite and load-dependent, like a real
 * supply), and — depending on type — the AC frequency or the pulse frequency + duty cycle. Output
 * power is computed from what the circuit actually draws, not the nameplate, so a lightly-loaded
 * generator honestly reports less than its rating.
 */
public class TileReeGenerator extends TileReeDeviceBase implements ISyncedGuiHost {

    // Fixed socket pixels: + on the top-front edge, − just below it (rendered red/black).
    private static final WireVoxel PLUS_SOCKET = new WireVoxel(8, 10, 0, Polarity.POSITIVE);
    private static final WireVoxel MINUS_SOCKET = new WireVoxel(8, 5, 0, Polarity.NEGATIVE);

    // --- configurable nameplate ---
    private CurrentType type = CurrentType.DC;
    private double voltage = 120.0;        // open-circuit volts
    private double outputResistance = 1.0; // series ohms -> bounds current
    private double frequency = 50.0;       // Hz (AC sinusoid / pulse rate)
    private double dutyCycle = 0.5;        // pulsed-DC on-fraction

    // --- last solved operating point (for the GUI / readout) ---
    private ElectricalSignal lastOutput = ElectricalSignal.DEAD;

    // --- client-mirrored readout (synced as 16-bit fields; see get/setSyncField) ---
    private int clientType, clientVoltage, clientCurrentCentiA, clientPowerW, clientFreq;

    public TileReeGenerator() {
        // Sockets are wire cells too, so they render and fuse.
        addVoxel(PLUS_SOCKET);
        addVoxel(MINUS_SOCKET);
    }

    // ------------------------------------------------------------------
    // IReeDevice
    // ------------------------------------------------------------------

    @Override
    public List<Terminal> terminals() {
        return List.of(new Terminal("+", Polarity.POSITIVE, PLUS_SOCKET),
                       new Terminal("-", Polarity.NEGATIVE, MINUS_SOCKET));
    }

    @Override
    public double driveFrequency() {
        // AC is solved as a phasor at this frequency; PULSED_DC too — a ZVS-style chopped drive is
        // exactly high-frequency energy, and the coil's reactance + core losses must see it (this
        // is what makes induction heating work from a pulsed generator).
        return type == CurrentType.AC || type == CurrentType.PULSED_DC ? frequency : 0;
    }

    @Override
    public Drive drive() {
        // What this generator drives onto the grid, for display: its configured waveform + frequency.
        double f = (type == CurrentType.AC || type == CurrentType.PULSED_DC) ? frequency : 0;
        return new Drive(type, f, type == CurrentType.PULSED_DC ? dutyCycle : 1);
    }

    /** Component indices of this generator's source and output resistance in the current solve. */
    private int sourceComp = -1;

    @Override
    public void stamp(Circuit circuit, Map<String, Integer> terminalNodes) {
        int plus = terminalNodes.get("+");
        int minus = terminalNodes.get("-");
        // Thevenin model of a real supply: an ideal EMF from − to an internal node, then the output
        // resistance out to the + terminal. The time-domain solver drives the REAL waveform: DC, a
        // sine whose RMS is the configured voltage, or a square pulse train at the duty cycle.
        com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform wave = switch (type) {
            case DC -> com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform.dc(voltage);
            case AC -> com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform.sine(voltage, frequency);
            case PULSED_DC -> com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform.square(voltage, frequency, dutyCycle);
        };
        if (outputResistance > 0) {
            int internal = circuit.newInternalNode();
            sourceComp = circuit.addComponent(new Component.VoltageSource(internal, minus, wave));
            circuit.add(new Component.Resistor(internal, plus, outputResistance));
        } else {
            sourceComp = circuit.addComponent(new Component.VoltageSource(plus, minus, wave));
        }
    }

    @Override
    public void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes) {
        if (world == null || world.isRemote || !solution.isValid()) {
            lastOutput = ElectricalSignal.DEAD;
            return;
        }
        int plus = terminalNodes.get("+");
        int minus = terminalNodes.get("-");
        double vOut = solution.voltageAcross(plus, minus);
        // Delivered current: true RMS through THIS generator's own source.
        double iOut = solution.componentCurrentRms(sourceComp);
        lastOutput = switch (type) {
            case DC -> ElectricalSignal.dc(vOut, iOut);
            case AC -> ElectricalSignal.ac(vOut, iOut, frequency, solution.voltage(plus).arg());
            case PULSED_DC -> ElectricalSignal.pulsed(voltage, iOut, frequency, dutyCycle);
        };
    }

    // ------------------------------------------------------------------
    // Configuration API (for a GUI / wrench; persisted)
    // ------------------------------------------------------------------

    public ElectricalSignal output()      { return lastOutput; }
    public CurrentType currentType()      { return type; }
    public double configuredVoltage()     { return voltage; }
    public double configuredFrequency()   { return frequency; }
    public double configuredDutyCycle()   { return dutyCycle; }

    public void setCurrentType(CurrentType t) { this.type = t; markDirty(); }
    public void setVoltage(double v)          { this.voltage = Math.max(0, v); markDirty(); }
    public void setFrequency(double f)        { this.frequency = Math.max(0, f); markDirty(); }
    public void setDutyCycle(double d)        { this.dutyCycle = Math.min(1, Math.max(0, d)); markDirty(); }
    public void setOutputResistance(double r) { this.outputResistance = Math.max(0, r); markDirty(); }

    // ------------------------------------------------------------------
    // GUI (ISyncedGuiHost)
    // ------------------------------------------------------------------

    // Button ids.
    private static final int BTN_TYPE = 0;
    private static final int BTN_V_UP = 1, BTN_V_DOWN = 2;
    private static final int BTN_F_UP = 3, BTN_F_DOWN = 4;
    private static final int BTN_D_UP = 5, BTN_D_DOWN = 6;
    private static final int BTN_R_UP = 7, BTN_R_DOWN = 8;

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.ree_generator.name");

        // Row of config steppers: label + [-]/[+] buttons. Procedural buttons (no texture art).
        b.label(8, 20, 0x404040, () -> "Type: " + typeName());
        b.button(BTN_TYPE, 96, 18, 20, 12, null, 0, 0, null);
        b.label(120, 20, 0x606060, () -> "cycle");

        b.label(8, 34, 0x404040, () -> String.format("EMF: %.0f V", displayVoltage()));
        b.button(BTN_V_DOWN, 96, 32, 12, 12, null, 0, 0, null);
        b.button(BTN_V_UP, 110, 32, 12, 12, null, 0, 0, null);

        b.label(8, 48, 0x404040, () -> String.format("Freq: %.0f Hz", displayFreq()));
        b.button(BTN_F_DOWN, 96, 46, 12, 12, null, 0, 0, null);
        b.button(BTN_F_UP, 110, 46, 12, 12, null, 0, 0, null);

        b.label(8, 62, 0x404040, () -> String.format("Duty: %.0f%%", configuredDutyCycle() * 100));
        b.button(BTN_D_DOWN, 96, 60, 12, 12, null, 0, 0, null);
        b.button(BTN_D_UP, 110, 60, 12, 12, null, 0, 0, null);

        b.label(8, 76, 0x404040, () -> String.format("Rout: %.1f Ω", outputResistance));
        b.button(BTN_R_DOWN, 96, 74, 12, 12, null, 0, 0, null);
        b.button(BTN_R_UP, 110, 74, 12, 12, null, 0, 0, null);

        // Live operating-point readout (from the last solve).
        b.label(8, 94, 0x1B5E20, this::readoutLine);

        b.playerInventory(playerInv);
    }

    @Override
    public void onButton(int id, EntityPlayer player) {
        switch (id) {
            case BTN_TYPE -> setCurrentType(CurrentType.values()[(type.ordinal() + 1) % CurrentType.values().length]);
            case BTN_V_UP   -> setVoltage(voltage + 10);
            case BTN_V_DOWN -> setVoltage(voltage - 10);
            case BTN_F_UP   -> setFrequency(frequency + 10);
            case BTN_F_DOWN -> setFrequency(frequency - 10);
            case BTN_D_UP   -> setDutyCycle(dutyCycle + 0.05);
            case BTN_D_DOWN -> setDutyCycle(dutyCycle - 0.05);
            case BTN_R_UP   -> setOutputResistance(outputResistance + 0.5);
            case BTN_R_DOWN -> setOutputResistance(outputResistance - 0.5);
            default -> { return; }
        }
        markDirty();
        if (world != null) world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
    }

    private boolean isServer() { return world != null && !world.isRemote; }

    private String typeName() {
        int t = isServer() ? type.ordinal() : clientType;
        return switch (CurrentType.values()[Math.min(t, CurrentType.values().length - 1)]) {
            case DC -> "DC"; case AC -> "AC"; case PULSED_DC -> "Pulsed DC";
        };
    }
    private double displayVoltage() { return isServer() ? voltage : clientVoltage; }
    private double displayFreq()    { return isServer() ? frequency : clientFreq; }

    private String readoutLine() {
        double v = isServer() ? lastOutput.voltage() : clientVoltage;
        double i = isServer() ? lastOutput.current() : clientCurrentCentiA / 100.0;
        double p = isServer() ? lastOutput.power()   : clientPowerW;
        return String.format("Out: %.1f V  %.2f A  %.0f W", v, i, p);
    }

    // Fields: 0 type, 1 configured V, 2 output current (centi-amps), 3 output power (W), 4 freq.
    @Override public int getSyncFieldCount() { return 5; }
    @Override public int getSyncField(int id) {
        return switch (id) {
            case 0 -> type.ordinal();
            case 1 -> clamp((int) Math.round(voltage));
            case 2 -> clamp((int) Math.round(lastOutput.current() * 100));
            case 3 -> clamp((int) Math.round(lastOutput.power()));
            case 4 -> clamp((int) Math.round(frequency));
            default -> 0;
        };
    }
    @Override public void setSyncField(int id, int value) {
        switch (id) {
            case 0 -> clientType = value;
            case 1 -> clientVoltage = value;
            case 2 -> clientCurrentCentiA = value;
            case 3 -> clientPowerW = value;
            case 4 -> clientFreq = value;
        }
    }

    /** Window properties are 16-bit; clamp to a short's positive range. */
    private static int clamp(int v) { return Math.max(0, Math.min(Short.MAX_VALUE, v)); }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setByte("CurType", (byte) type.ordinal());
        tag.setDouble("Voltage", voltage);
        tag.setDouble("OutR", outputResistance);
        tag.setDouble("Freq", frequency);
        tag.setDouble("Duty", dutyCycle);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        CurrentType[] types = CurrentType.values();
        int ord = tag.getByte("CurType");
        type = (ord >= 0 && ord < types.length) ? types[ord] : CurrentType.DC;
        voltage = tag.getDouble("Voltage");
        outputResistance = tag.getDouble("OutR");
        frequency = tag.getDouble("Freq");
        dutyCycle = tag.getDouble("Duty");
    }
}

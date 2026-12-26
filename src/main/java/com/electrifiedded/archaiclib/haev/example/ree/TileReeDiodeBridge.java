package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.ISyncedGuiHost;
import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.wire.TileReeDeviceBase;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;

import java.util.List;
import java.util.Map;

/**
 * The first Realistic Energy Engine mechanism: a <b>diode-bridge rectifier</b>. Four diodes wired as
 * a full bridge convert an AC (or either-polarity DC) input on one pair of terminals into a
 * fixed-polarity DC output on the other pair — the classic {@code AC → DC} building block.
 *
 * <p>Four socket pixels: AC input {@code A1}/{@code A2} on one face edge, DC output {@code +}/{@code −}
 * on another. Whatever the instantaneous input polarity, the bridge steers current so the output +
 * is always the higher potential (see {@code CircuitSolverTest#fullBridgeRectifier*}). Output is
 * roughly {@code |Vin| − 2·Vf} (two diode drops in the conducting path).
 */
public class TileReeDiodeBridge extends TileReeDeviceBase implements ISyncedGuiHost {

    // AC input pair (both live rails, no fixed polarity — modelled as POSITIVE sockets so they
    // fuse only with same-tagged wires; the "AC" nature is in how they're driven, not the pixel).
    private static final WireVoxel AC1 = new WireVoxel(3, 8, 0, Polarity.POSITIVE);
    private static final WireVoxel AC2 = new WireVoxel(6, 8, 0, Polarity.NEGATIVE);
    // DC output pair.
    private static final WireVoxel OUT_PLUS = new WireVoxel(10, 8, 0, Polarity.POSITIVE);
    private static final WireVoxel OUT_MINUS = new WireVoxel(13, 8, 0, Polarity.NEGATIVE);

    private double lastOutputVoltage;
    private int clientOutputV;

    public TileReeDiodeBridge() {
        addVoxel(AC1);
        addVoxel(AC2);
        addVoxel(OUT_PLUS);
        addVoxel(OUT_MINUS);
    }

    @Override
    public List<Terminal> terminals() {
        return List.of(
                new Terminal("A1", Polarity.POSITIVE, AC1),
                new Terminal("A2", Polarity.NEGATIVE, AC2),
                new Terminal("+", Polarity.POSITIVE, OUT_PLUS),
                new Terminal("-", Polarity.NEGATIVE, OUT_MINUS));
    }

    @Override
    public void stamp(Circuit circuit, Map<String, Integer> terminalNodes) {
        int a1 = terminalNodes.get("A1");
        int a2 = terminalNodes.get("A2");
        int outP = terminalNodes.get("+");
        int outM = terminalNodes.get("-");
        // Full bridge of 1N4007-class junctions (Shockley, 0.93 V @ 1 A): whichever AC leg is higher
        // feeds out+, the other returns via out−. Solved in the time domain, so the output really is
        // pulsating DC — add a reservoir capacitor across +/− to smooth it.
        double is = Component.ShockleyDiode.saturationFor(0.9, 1.0, 1.8);
        circuit.add(new Component.ShockleyDiode(a1, outP, is, 1.8, 1000));  // A1 -> +
        circuit.add(new Component.ShockleyDiode(a2, outP, is, 1.8, 1000));  // A2 -> +
        circuit.add(new Component.ShockleyDiode(outM, a1, is, 1.8, 1000));  // − -> A1
        circuit.add(new Component.ShockleyDiode(outM, a2, is, 1.8, 1000));  // − -> A2
    }

    @Override
    public void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes) {
        if (world == null || world.isRemote || !solution.isValid()) {
            lastOutputVoltage = 0;
            return;
        }
        // A DC meter reads the average of the rectified waveform.
        lastOutputVoltage = Math.abs(solution.voltageMean(terminalNodes.get("+"), terminalNodes.get("-")));
    }

    /** The rectified DC output voltage from the last solve (for a GUI / meter). */
    public double outputVoltage() {
        return lastOutputVoltage;
    }

    // ------------------------------------------------------------------
    // GUI (ISyncedGuiHost) — read-only meter
    // ------------------------------------------------------------------

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.ree_diode_bridge.name");
        b.label(8, 22, 0x404040, () -> "Full-bridge rectifier (AC → DC)");
        b.label(8, 40, 0x1B5E20, () -> {
            double v = (world != null && !world.isRemote) ? lastOutputVoltage : clientOutputV;
            return String.format("DC output: %.1f V", v);
        });
        b.playerInventory(playerInv);
    }

    @Override public int getSyncFieldCount() { return 1; }
    @Override public int getSyncField(int id) {
        return Math.max(0, Math.min(Short.MAX_VALUE, (int) Math.round(lastOutputVoltage)));
    }
    @Override public void setSyncField(int id, int value) {
        if (id == 0) clientOutputV = value;
    }
}

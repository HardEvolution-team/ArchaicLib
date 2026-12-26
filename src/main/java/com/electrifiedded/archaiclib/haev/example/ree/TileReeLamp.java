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
 * A Realistic Energy Engine consumer whose work is <em>visible in the world</em>: an incandescent
 * lamp. It's a resistive load across its +/− sockets (like {@link TileReeLoad}) but, after each
 * solve, it decides whether it is <b>lit</b> — the delivered voltage clears a striking threshold —
 * and if so emits block light proportional to the real power it dissipates. The {@code
 * WireTileRenderer} draws a glowing filament when lit, so a powered lamp actually lights up the room;
 * an under-driven one stays dark. This is the "add an energy consumer" ask made legible: you can see
 * the current being drawn.
 *
 * <p>Brightness scales with power up to {@link #fullBrightnessWatts}; the block's light value is
 * recomputed and the chunk relit whenever the lit level changes.
 */
public class TileReeLamp extends TileReeDeviceBase implements ISyncedGuiHost {

    private static final WireVoxel PLUS_SOCKET = new WireVoxel(8, 10, 0, Polarity.POSITIVE);
    private static final WireVoxel MINUS_SOCKET = new WireVoxel(8, 5, 0, Polarity.NEGATIVE);

    /** Filament resistance (ohms). A 120 V supply across 240 Ω draws ~0.5 A ≈ 60 W. */
    private double resistanceOhms = 240.0;
    /** Below this delivered voltage the lamp stays dark (a real bulb barely glows under-driven). */
    private double strikeVoltage = 40.0;
    /** Power at which the lamp reaches full brightness (light level 15). */
    private double fullBrightnessWatts = 60.0;

    private double lastVoltage;
    private double lastCurrent;
    /** The waveform flowing through the lamp, from the grid's source (for the readout). */
    private Drive lastDrive = Drive.DC;
    /** 0..15 emitted light level from the last solve; drives getLightValue + the filament glow.
     *  Synced to the client by the tile-update packet (see writeToNBT/onDataPacket), so it is the
     *  source of truth on both sides — {@link #lightLevel()} reads it directly. */
    private int lightLevel;

    // Client-mirrored GUI readout (voltage/current/power + drive; light rides the block-update packet).
    private int clientVoltage, clientCurrentCentiA, clientPowerW;
    private int clientDriveType, clientFreq;

    public TileReeLamp() {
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
    public void stamp(Circuit circuit, Map<String, Integer> terminalNodes) {
        circuit.add(new Component.Resistor(terminalNodes.get("+"), terminalNodes.get("-"), resistanceOhms));
    }

    @Override
    public void onSolved(Circuit.Solution solution, Map<String, Integer> terminalNodes, Drive drive) {
        lastDrive = drive;
        if (world == null || world.isRemote || !solution.isValid()) {
            setOperatingPoint(0, 0);
            return;
        }
        double v = solution.voltageAcross(terminalNodes.get("+"), terminalNodes.get("-"));
        double i = resistanceOhms > 0 ? v / resistanceOhms : 0;
        setOperatingPoint(v, i);
    }

    /** Update V/I, recompute the emitted light level, and relight the chunk if it changed. */
    private void setOperatingPoint(double v, double i) {
        lastVoltage = v;
        lastCurrent = i;
        int newLight = computeLight(v, v * i);
        if (newLight != lightLevel) {
            lightLevel = newLight;
            if (world != null && !world.isRemote) {
                // Light value is read off the tile; force a light + client update.
                world.checkLightFor(net.minecraft.world.EnumSkyBlock.BLOCK, pos);
                world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
                markDirty();
            }
        }
    }

    /** 0 when below the strike voltage, else 1..15 scaled by power up to {@link #fullBrightnessWatts}. */
    private int computeLight(double voltage, double watts) {
        if (voltage < strikeVoltage || watts <= 0) return 0;
        double frac = Math.min(1.0, watts / fullBrightnessWatts);
        return Math.max(1, (int) Math.round(frac * 15));
    }

    public boolean isLit() { return lightLevel > 0; }
    public int lightLevel() { return lightLevel; }
    public double voltage() { return lastVoltage; }
    public double current() { return lastCurrent; }
    public double power()   { return lastVoltage * lastCurrent; }

    // ------------------------------------------------------------------
    // GUI (ISyncedGuiHost)
    // ------------------------------------------------------------------

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.ree_lamp.name");
        b.label(8, 22, 0x404040, () -> String.format("Filament: %.0f Ω", resistanceOhms));
        b.label(8, 38, 0x1B5E20, this::readoutLine);
        b.label(8, 52, 0x0D47A1, this::waveformLine);
        b.label(8, 66, 0xB8860B, () -> isLit()
                ? String.format("LIT  (light %d/15)", lightLevel)
                : "dark (under-driven)");
        b.playerInventory(playerInv);
    }

    private boolean isServer() { return world != null && !world.isRemote; }

    private String readoutLine() {
        double v = isServer() ? lastVoltage : clientVoltage;
        double i = isServer() ? lastCurrent : clientCurrentCentiA / 100.0;
        double p = isServer() ? power()     : clientPowerW;
        return String.format("%.1f V  %.2f A  %.0f W", v, i, p);
    }

    /** The kind of current flowing through the lamp: "DC", "AC 50 Hz", "Pulsed DC 30 Hz". */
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

    // GUI readout fields: 0 voltage, 1 current (centi-amps), 2 power (W), 3 drive type, 4 freq. The
    // light level is not a GUI field — it rides the tile-update packet (writeToNBT) so the world
    // lights up with the GUI closed; onDataPacket relights the client when it changes.
    @Override public int getSyncFieldCount() { return 5; }
    @Override public int getSyncField(int id) {
        return switch (id) {
            case 0 -> clamp((int) Math.round(lastVoltage));
            case 1 -> clamp((int) Math.round(lastCurrent * 100));
            case 2 -> clamp((int) Math.round(power()));
            case 3 -> lastDrive.type().ordinal();
            case 4 -> clamp((int) Math.round(lastDrive.frequencyHz()));
            default -> 0;
        };
    }
    @Override public void setSyncField(int id, int value) {
        switch (id) {
            case 0 -> clientVoltage = value;
            case 1 -> clientCurrentCentiA = value;
            case 2 -> clientPowerW = value;
            case 3 -> clientDriveType = value;
            case 4 -> clientFreq = value;
        }
    }

    private static int clamp(int v) { return Math.max(0, Math.min(Short.MAX_VALUE, v)); }

    // ------------------------------------------------------------------
    // NBT + client sync
    // ------------------------------------------------------------------

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setDouble("Ohms", resistanceOhms);
        tag.setInteger("Light", lightLevel);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        if (tag.hasKey("Ohms")) resistanceOhms = tag.getDouble("Ohms");
        lightLevel = tag.getInteger("Light");
    }

    /** On the client, the block-update packet delivers the new light level — relight around us. */
    @Override
    public void onDataPacket(net.minecraft.network.NetworkManager mgr,
                             net.minecraft.network.play.server.SPacketUpdateTileEntity pkt) {
        super.onDataPacket(mgr, pkt); // reads NBT (incl. Light) via TileWireHostBase
        if (world != null && world.isRemote) {
            world.checkLightFor(net.minecraft.world.EnumSkyBlock.BLOCK, pos);
            world.markBlockRangeForRenderUpdate(pos, pos);
        }
    }
}

package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.ISyncedGuiHost;
import com.electrifiedded.archaiclib.haev.api.ree.SiFormat;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartParam;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual;
import com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.world.World;

import java.util.List;
import java.util.function.Supplier;

/**
 * The tuning + measurement window of a part, built on the framework's {@link ISyncedGuiHost}. The
 * server side reads the live {@link PartInstance}; the client side reads values synced as window
 * properties (each double travels as a float split into two 16-bit fields).
 *
 * <p>Layout: one row per parameter with {@code «  ‹  ›  »} (decade / series step) — or {@code ‹ ›}
 * for a choice — then live readouts: voltage, current, dissipated power, body temperature, the
 * part's own extras (charge, state of charge, brightness, gain…), and a status line.
 */
public final class PartGuiHost implements ISyncedGuiHost {

    private static final int BTN_TOGGLE = 900;
    /** volts, amps, watts, temp, then the extras. */
    private static final int READOUTS = 4 + PartInstance.MAX_EXTRAS;

    private final PartDefinition def;
    private final int partId;
    // Server side
    private final World world;
    private final PartInstance part;
    // Client side mirrors
    private final PartVisual clientVisual;
    private final double[] clientParams;
    private final double[] clientReadouts = new double[READOUTS];
    private int clientFlags;
    private final int[] rawFields;

    private PartGuiHost(PartDefinition def, int partId, World world, PartInstance part, PartVisual clientVisual) {
        this.def = def;
        this.partId = partId;
        this.world = world;
        this.part = part;
        this.clientVisual = clientVisual;
        this.clientParams = new double[def.params().size()];
        for (int i = 0; i < clientParams.length; i++) {
            clientParams[i] = clientVisual != null ? clientVisual.param(i) : def.params().get(i).defaultValue();
        }
        this.rawFields = new int[getSyncFieldCount()];
    }

    public static PartGuiHost server(World world, PartInstance part) {
        return new PartGuiHost(part.def(), part.id(), world, part, null);
    }

    public static PartGuiHost client(PartDefinition def, int partId, PartVisual visual) {
        return new PartGuiHost(def, partId, null, null, visual);
    }

    private boolean server() { return part != null; }

    private double param(int i) { return server() ? part.param(i) : clientParams[i]; }

    private double readout(int i) {
        if (!server()) return clientReadouts[i];
        return switch (i) {
            case 0 -> part.volts();
            case 1 -> part.amps();
            case 2 -> part.watts();
            case 3 -> part.temperatureC();
            default -> part.extra(i - 4);
        };
    }

    private boolean burned() { return server() ? part.burned() : (clientFlags & 1) != 0; }

    private boolean toggled() { return server() ? part.toggled() : (clientFlags & 2) != 0; }

    private int faults() { return server() ? part.faults() : (clientFlags >> 2) & 0x3FFF; }

    // ------------------------------------------------------------------
    // Layout
    // ------------------------------------------------------------------

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer inv, EntityPlayer player) {
        b.title(def.displayName());
        int y = 20;
        List<PartParam> params = def.params();
        for (int i = 0; i < params.size(); i++) {
            final int idx = i;
            PartParam p = params.get(i);
            b.label(8, y + 3, 0x404040, () -> p.label() + ": " + p.format(param(idx)));
            if (p.kind() == PartParam.Kind.SERIES) {
                b.button(10 * i, 112, y, 13, 13, "«");
                b.button(10 * i + 1, 126, y, 13, 13, "‹");
                b.button(10 * i + 2, 140, y, 13, 13, "›");
                b.button(10 * i + 3, 154, y, 13, 13, "»");
            } else {
                b.button(10 * i + 1, 140, y, 13, 13, "‹");
                b.button(10 * i + 2, 154, y, 13, 13, "›");
            }
            y += 16;
        }
        if (def.toggleOnUse()) {
            b.label(8, y + 3, 0x404040, () -> "State: " + (toggled() ? "§2ON (closed)" : "§4OFF (open)"));
            b.button(BTN_TOGGLE, 120, y, 47, 13, "Toggle");
            y += 16;
        }
        y += 4;
        line(b, y, 0x1B5E20, () -> "Voltage: " + SiFormat.format(readout(0), "V"));
        line(b, y + 11, 0x0D47A1, () -> "Current: " + SiFormat.format(readout(1), "A"));
        line(b, y + 22, 0x6D4C00, () -> "Power: " + SiFormat.format(readout(2), "W"));
        line(b, y + 33, 0x8B1A1A, () -> String.format("Temperature: %.0f °C", readout(3)));
        y += 44;
        String[] labels = def.extraLabels();
        String[] units = def.extraUnits();
        for (int e = 0; e < Math.min(PartInstance.MAX_EXTRAS, labels.length); e++) {
            final int ei = e;
            String unit = ei < units.length ? units[ei] : "";
            line(b, y, 0x404040, () -> labels[ei] + ": " + formatExtra(readout(4 + ei), unit));
            y += 11;
        }
        y += 3;
        line(b, y, 0x404040, this::statusLine);
        // A little breathing room under the status line.
        b.label(8, y + 12, 0x404040, () -> "");
    }

    private static void line(GuiBuilder b, int y, int color, Supplier<String> text) {
        b.label(8, y, color, text);
    }

    private static String formatExtra(double v, String unit) {
        if (unit.equals("%")) return String.format("%.0f %%", v);
        if (unit.isEmpty()) return String.format("%.0f", v);
        return SiFormat.format(v, unit);
    }

    private String statusLine() {
        if (burned()) {
            String how = server() ? def.failureDescription(part) : "destroyed";
            return "§4§lFAILED §r§4(" + how + ")";
        }
        if (faults() > 0) {
            String note = server() ? def.statusNote(part) : null;
            return "\u00A7c" + (note != null ? note : faults() + " internal component(s) failed");
        }
        double t = readout(3);
        if (server()) {
            double fail = def.failTemperature(part);
            if (t > 0.75 * fail) return "§6Overheating!";
        } else if (t > 120) {
            return "§6Running hot";
        }
        return Math.abs(readout(1)) > 1e-9 || Math.abs(readout(0)) > 1e-6 ? "§2Operating" : "§8Idle";
    }

    // ------------------------------------------------------------------
    // Buttons (server)
    // ------------------------------------------------------------------

    @Override
    public void onButton(int id, EntityPlayer player) {
        if (!server() || world == null) return;
        if (id == BTN_TOGGLE) {
            ReePartManager.INSTANCE.toggle(world, partId);
            return;
        }
        int param = id / 10, action = id % 10;
        if (param < 0 || param >= def.params().size()) return;
        switch (action) {
            case 0 -> ReePartManager.INSTANCE.adjustParam(world, partId, param, -1, true);
            case 1 -> ReePartManager.INSTANCE.adjustParam(world, partId, param, -1, false);
            case 2 -> ReePartManager.INSTANCE.adjustParam(world, partId, param, +1, false);
            case 3 -> ReePartManager.INSTANCE.adjustParam(world, partId, param, +1, true);
            default -> {}
        }
    }

    @Override
    public boolean isUsableBy(EntityPlayer player) {
        return !server() || ReePartManager.INSTANCE.get(world, partId) != null;
    }

    // ------------------------------------------------------------------
    // Field sync: [0] flags, then 2 fields per param, then 2 per readout
    // ------------------------------------------------------------------

    @Override
    public int getSyncFieldCount() { return 1 + 2 * def.params().size() + 2 * READOUTS; }

    @Override
    public int getSyncField(int id) {
        if (id == 0) return (burned() ? 1 : 0) | (toggled() ? 2 : 0) | (Math.min(0x3FFF, faults()) << 2);
        int k = id - 1;
        int np = def.params().size();
        double v = k < 2 * np ? param(k / 2) : readout((k - 2 * np) / 2);
        int bits = Float.floatToIntBits((float) v);
        return (k % 2 == 0 ? bits >>> 16 : bits) & 0xFFFF;
    }

    @Override
    public void setSyncField(int id, int value) {
        if (id < 0 || id >= rawFields.length) return;
        rawFields[id] = value & 0xFFFF;
        if (id == 0) { clientFlags = rawFields[0]; return; }
        int k = id - 1;
        int hiField = 1 + (k & ~1);
        float f = Float.intBitsToFloat((rawFields[hiField] << 16) | rawFields[hiField + 1]);
        int np = def.params().size();
        if (k < 2 * np) clientParams[k / 2] = f;
        else clientReadouts[(k - 2 * np) / 2] = f;
    }
}

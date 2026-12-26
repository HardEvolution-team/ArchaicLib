package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.electrifiedded.archaiclib.haev.api.ree.CurrentType;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartModel;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartParam;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A part defined entirely by a JSON schematic: its pins (connection points), body, look, the
 * netlist of components inside, GUI controls and readouts. Built by {@link SchematicParser}; ids are
 * prefixed {@code schematic:}.
 *
 * <p>Nothing here second-guesses the file: values are used verbatim, and the module or its
 * components only fail where the file sets limits.
 */
public final class SchematicPart extends PartDefinition {

    public static final String ID_PREFIX = "schematic:";

    /** A GUI control bound to one component property. */
    record Control(SchematicComponent comp, String key, PartParam param, double[] optionValues) {}

    /** An extra readout line. */
    record Readout(String label, String unit, SchematicComponent comp, String quantity, String netA, String netB) {}

    /**
     * A model box in local pixel coordinates. {@code lit} ≥ 0 blends toward that colour with the
     * brightness of light channel {@code channel} (-1 = the brightest LED).
     */
    record BoxSpec(double[] from, double[] to, int color, int lit, int channel) {}

    private final String name;
    private final String source;
    private final List<String> description;
    final List<Pin> pins;
    final List<int[]> body;
    final List<BoxSpec> model;
    final List<SchematicComponent> comps;
    final List<Control> controls;
    final List<Readout> readouts;
    final String[] displayVoltage;     // nets for the main voltage readout
    final SchematicComponent displayCurrent;
    final double rth, cth, maxTemperature;
    final SchematicComponent toggle;
    private final int stateSize;

    SchematicPart(String id, String name, String source, List<String> description, List<Pin> pins,
                  List<int[]> body, List<BoxSpec> model, List<SchematicComponent> comps,
                  List<Control> controls, List<Readout> readouts, String[] displayVoltage,
                  SchematicComponent displayCurrent, double rth, double cth, double maxTemperature,
                  SchematicComponent toggle) {
        super(ID_PREFIX + id, name);
        this.name = name;
        this.source = source;
        this.description = description;
        this.pins = pins;
        this.body = body;
        this.model = model;
        this.comps = comps;
        this.controls = controls;
        this.readouts = readouts;
        this.displayVoltage = displayVoltage;
        this.displayCurrent = displayCurrent;
        this.rth = rth;
        this.cth = cth;
        this.maxTemperature = maxTemperature;
        this.toggle = toggle;
        int base = 0, ledChannel = 0;
        for (SchematicComponent c : comps) {
            if (c instanceof SchematicComponents.Diode d && d.led) {
                d.channel = Math.min(PartVisual.GLOW_CHANNELS - 1, ledChannel++);
            }
        }
        for (int i = 0; i < comps.size(); i++) {
            SchematicComponent c = comps.get(i);
            c.stateBase = base;
            c.index = i;
            base += c.stateCount();
        }
        this.stateSize = base;
    }

    /** The JSON text this definition was built from (sent to clients verbatim). */
    public String source() { return source; }

    public List<String> description() { return description; }

    public List<SchematicComponent> components() { return comps; }

    SchematicComponent toggleTarget() { return toggle; }

    // ------------------------------------------------------------------
    // Controls
    // ------------------------------------------------------------------

    int controlFor(SchematicComponent c, String key) {
        for (int i = 0; i < controls.size(); i++) {
            Control ctl = controls.get(i);
            if (ctl.comp == c && ctl.key.equals(key)) return i;
        }
        return -1;
    }

    double controlValue(PartInstance p, int i) {
        Control ctl = controls.get(i);
        double v = p.param(i);
        if (ctl.optionValues != null) {
            int idx = (int) Math.max(0, Math.min(ctl.optionValues.length - 1, Math.round(v)));
            return ctl.optionValues[idx];
        }
        return v;
    }

    // ------------------------------------------------------------------
    // PartDefinition
    // ------------------------------------------------------------------

    @Override public List<Pin> pins() { return pins; }

    @Override public List<int[]> bodyCells() { return body; }

    @Override
    public List<PartParam> params() {
        List<PartParam> out = new ArrayList<>();
        for (Control c : controls) out.add(c.param);
        return out;
    }

    @Override public int stateSize() { return stateSize; }

    @Override
    public void initState(PartInstance part) {
        for (SchematicComponent c : comps) c.initState(part);
        if (toggle != null) part.setToggled(toggle.num.getOrDefault("closed", 1.0) >= 0.5);
    }

    @Override public boolean toggleOnUse() { return toggle != null; }

    @Override
    public IReeDevice.Drive drive(PartInstance part) {
        double f = 0;
        CurrentType type = CurrentType.DC;
        for (SchematicComponent c : comps) {
            if (c instanceof SchematicComponents.VSource v) {
                int w = (int) Math.round(v.num.get("waveform"));
                if (w == 0) continue;
                double fr = v.num.get("frequency");
                if (fr > f) {
                    f = fr;
                    type = w == 1 ? CurrentType.AC : CurrentType.PULSED_DC;
                }
            }
        }
        return f > 0 ? new IReeDevice.Drive(type, f, 1) : IReeDevice.Drive.DC;
    }

    @Override
    public void stamp(PartInstance part, Circuit circuit, Map<String, Integer> pinNodes) {
        SchematicContext ctx = new SchematicContext(this, part, circuit, pinNodes);
        for (SchematicComponent c : comps) c.stamp(ctx);
        lastNets.put(part.id(), ctx);
    }

    /** The node map of the last stamp per part (readouts need internal nets after the solve). */
    private final java.util.Map<Integer, SchematicContext> lastNets = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void onSolved(PartInstance part, Circuit.Solution s, Map<String, Integer> pinNodes, double seconds) {
        SchematicContext ctx = lastNets.remove(part.id());
        if (ctx == null) ctx = new SchematicContext(this, part, null, pinNodes);
        double heat = 0;
        double[] glows = new double[PartVisual.GLOW_CHANNELS];
        int faults = 0;
        for (SchematicComponent c : comps) {
            heat += c.read(ctx, s, seconds);
            if (c.broken(part)) faults++;
            if (c instanceof SchematicComponents.Diode d && d.led && !c.broken(part)) {
                double b = d.brightness(s);
                glows[d.channel] = Math.max(glows[d.channel], b < 0.002 ? 0 : b);
            }
        }
        part.setFaults(faults);
        part.setGlowChannels(glows);

        double v = 0;
        if (displayVoltage != null && ctx.hasNet(displayVoltage[0]) && ctx.hasNet(displayVoltage[1])) {
            v = s.voltageAcross(ctx.node(displayVoltage[0]), ctx.node(displayVoltage[1]));
        }
        double i = displayCurrent != null ? displayCurrent.currentRms(s) : 0;
        part.setReadout(v, i, heat);

        for (int k = 0; k < Math.min(PartInstance.MAX_EXTRAS, readouts.size()); k++) {
            part.setExtra(k, readoutValue(readouts.get(k), ctx, s, part));
        }
    }

    private double readoutValue(Readout r, SchematicContext ctx, Circuit.Solution s, PartInstance p) {
        if (r.netA != null) {
            if (!ctx.hasNet(r.netA) || !ctx.hasNet(r.netB)) return 0;
            int a = ctx.node(r.netA), b = ctx.node(r.netB);
            return switch (r.quantity) {
                case "mean" -> s.voltageMean(a, b);
                case "peak" -> s.voltagePeak(a, b);
                default -> s.voltageAcross(a, b);
            };
        }
        SchematicComponent c = r.comp;
        return switch (r.quantity) {
            case "current" -> c.currentRms(s);
            case "power" -> c.heat(s);
            case "temperature" -> c.temperature(p);
            case "state", "charge", "soc" -> c.stateReadout(p);
            case "energy" -> c.energy(p);
            case "brightness" -> c instanceof SchematicComponents.Diode d ? 100 * d.brightness(s) : 0;
            case "voltage" -> c.elems[0] >= 0 ? s.componentVoltageRms(c.elems[0]) : 0;
            default -> 0;
        };
    }

    @Override
    public String statusNote(PartInstance part) {
        List<String> bad = new ArrayList<>();
        for (SchematicComponent c : comps) {
            if (c.broken(part)) bad.add(c.id + " " + SchematicComponent.FAULT_TEXT[Math.min(c.fault(part), 6)]);
        }
        return bad.isEmpty() ? null : "Failed: " + String.join(", ", bad);
    }

    // Module-level thermal: only if the file gave one.
    @Override public double thermalResistance(PartInstance p) { return rth; }
    @Override public double thermalCapacity(PartInstance p) { return cth; }
    @Override public double failTemperature(PartInstance p) { return maxTemperature; }
    @Override public String failureDescription(PartInstance p) { return "overheated"; }

    @Override
    public String[] extraLabels() {
        String[] out = new String[Math.min(PartInstance.MAX_EXTRAS, readouts.size())];
        for (int i = 0; i < out.length; i++) out[i] = readouts.get(i).label;
        return out;
    }

    @Override
    public String[] extraUnits() {
        String[] out = new String[Math.min(PartInstance.MAX_EXTRAS, readouts.size())];
        for (int i = 0; i < out.length; i++) out[i] = readouts.get(i).unit;
        return out;
    }

    @Override
    public PartModel model(PartVisual v) {
        PartModel m = new PartModel();
        for (BoxSpec b : model) {
            double g = b.channel < 0 ? v.glow() : v.glow(b.channel);
            int col = b.lit >= 0 && !v.burned()
                    ? PartModel.mix(b.color, b.lit, Math.min(1, Math.sqrt(g)))
                    : PartModel.heatTint(b.color, v.temperatureC(), v.burned());
            if (b.lit >= 0 && g > 0.02 && !v.burned()) {
                m.glow(b.from[0], b.from[1], b.from[2], b.to[0], b.to[1], b.to[2], col);
            } else {
                m.box(b.from[0], b.from[1], b.from[2], b.to[0], b.to[1], b.to[2], col);
            }
        }
        return m;
    }

    public String displayNameText() { return name; }
}

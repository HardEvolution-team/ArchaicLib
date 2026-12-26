package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartThermal;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One element of a JSON schematic. The file is authoritative: every value is used exactly as written
 * (a 1000 F capacitor rated for 100 kV is simply a 1000 F capacitor that tolerates 100 kV), nothing is
 * clamped to "realistic" ranges and nothing breaks unless the file says when it should — the optional
 * {@code maxVoltage}, {@code maxReverseVoltage}, {@code maxCurrent}, {@code maxPower} limits and the
 * optional {@code thermal} block. {@code failMode} ("open"/"short") says how it dies.
 *
 * <p>Numeric properties live in one map so any of them can be bound to a GUI control. State per
 * component in the part's state array: {@code [fault code, temperature, own state…]}.
 */
public abstract class SchematicComponent {

    /** Fault codes stored in the component's first state slot. */
    public static final int OK = 0, OVERVOLTAGE = 1, OVERCURRENT = 2, OVERPOWER = 3, OVERHEAT = 4,
            REVERSE = 5, BLOWN = 6;

    static final String[] FAULT_TEXT = {"ok", "overvoltage", "overcurrent", "overpower", "overheated",
            "reverse polarity", "blown"};

    public final String id;
    public final String type;
    /** Net names, in the order the concrete type defines. */
    public final String[] nets;
    /** Every numeric property (bool = 0/1, enum = index), after defaults. */
    final Map<String, Double> num = new LinkedHashMap<>();
    final boolean failShort;
    final boolean hasThermal;

    int stateBase;
    int index;          // position in the schematic (for unique core ids)
    /** Circuit component indices stamped this solve; [0] is the primary element. */
    final int[] elems = new int[4];
    int nodeA, nodeB;

    protected SchematicComponent(String id, String type, String[] nets, JsonObject src, String where) {
        this.id = id;
        this.type = type;
        this.nets = nets;
        optional(src, "maxVoltage", Units.Kind.VOLT, where);
        optional(src, "maxReverseVoltage", Units.Kind.VOLT, where);
        optional(src, "maxCurrent", Units.Kind.AMP, where);
        optional(src, "maxPower", Units.Kind.WATT, where);
        JsonObject th = src.has("thermal") && src.get("thermal").isJsonObject() ? src.getAsJsonObject("thermal") : null;
        hasThermal = th != null;
        if (th != null) {
            num.put("rth", Units.parse(th.get("rth"), Units.Kind.KELVIN_PER_WATT, where + ".thermal.rth"));
            num.put("cth", Units.parse(th.get("cth"), Units.Kind.JOULE_PER_KELVIN, where + ".thermal.cth"));
            num.put("maxTemperature", th.has("maxTemperature")
                    ? Units.parse(th.get("maxTemperature"), Units.Kind.CELSIUS, where + ".thermal.maxTemperature")
                    : Double.POSITIVE_INFINITY);
        }
        String fm = src.has("failMode") ? src.get("failMode").getAsString() : "open";
        if (!fm.equals("open") && !fm.equals("short")) {
            throw new SchematicException(where + ".failMode: must be \"open\" or \"short\"");
        }
        failShort = fm.equals("short");
    }

    // ------------------------------------------------------------------
    // Property helpers (construction)
    // ------------------------------------------------------------------

    /** First present key among {@code keys} (aliases), or null. */
    static JsonElement any(JsonObject o, String... keys) {
        for (String k : keys) if (o.has(k)) return o.get(k);
        return null;
    }

    void required(JsonObject o, String key, Units.Kind kind, String where, String... aliases) {
        JsonElement e = any(o, concat(key, aliases));
        if (e == null) throw new SchematicException(where + ": " + type + " needs \"" + key + "\"");
        num.put(key, Units.parse(e, kind, where + "." + key));
    }

    void withDefault(JsonObject o, String key, Units.Kind kind, double def, String where, String... aliases) {
        JsonElement e = any(o, concat(key, aliases));
        num.put(key, e == null ? def : Units.parse(e, kind, where + "." + key));
    }

    void optional(JsonObject o, String key, Units.Kind kind, String where) {
        if (o.has(key)) num.put(key, Units.parse(o.get(key), kind, where + "." + key));
    }

    void bool(JsonObject o, String key, boolean def) {
        num.put(key, o.has(key) ? (o.get(key).getAsBoolean() ? 1.0 : 0.0) : (def ? 1.0 : 0.0));
    }

    private static String[] concat(String k, String[] aliases) {
        String[] out = new String[aliases.length + 1];
        out[0] = k;
        System.arraycopy(aliases, 0, out, 1, aliases.length);
        return out;
    }

    /** Keys a GUI control may bind to. */
    public java.util.Set<String> properties() { return num.keySet(); }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    /** Own state slots beyond [fault, temperature]. */
    int ownState() { return 0; }

    final int stateCount() { return 2 + ownState(); }

    void initState(PartInstance p) {
        p.setState(stateBase + 1, PartThermal.AMBIENT_C);
    }

    final int fault(PartInstance p) { return (int) p.state(stateBase); }

    final boolean broken(PartInstance p) { return fault(p) != OK; }

    final double temperature(PartInstance p) { return p.state(stateBase + 1); }

    final double own(PartInstance p, int i) { return p.state(stateBase + 2 + i); }

    final void setOwn(PartInstance p, int i, double v) { p.setState(stateBase + 2 + i, v); }

    // ------------------------------------------------------------------
    // Circuit
    // ------------------------------------------------------------------

    /** Stamp this element (or its failure replacement). */
    final void stamp(SchematicContext ctx) {
        java.util.Arrays.fill(elems, -1);
        nodeA = ctx.node(nets[0]);
        nodeB = nets.length > 1 ? ctx.node(nets[1]) : 0;
        for (String n : nets) ctx.circuit.observe(ctx.node(n));
        if (broken(ctx.part)) {
            if (failShort) elems[0] = ctx.circuit.addComponent(new Component.Resistor(nodeA, nodeB, 1e-3));
            return;
        }
        stampLive(ctx);
    }

    abstract void stampLive(SchematicContext ctx);

    /** Read the solve: update own state; return power turned into heat (W). */
    double readLive(SchematicContext ctx, Circuit.Solution s, double seconds) {
        return heat(s);
    }

    /** Sum of power absorbed by this element's circuit components (≥ 0 part only). */
    final double heat(Circuit.Solution s) {
        double p = 0;
        for (int e : elems) if (e >= 0) p += s.componentPower(e);
        return Math.max(0, p);
    }

    /** Readout: the element's main current (RMS). */
    double currentRms(Circuit.Solution s) { return elems[0] >= 0 ? s.componentCurrentRms(elems[0]) : 0; }

    /** A type-specific "state" readout (charge voltage, coil current, state of charge…). */
    double stateReadout(PartInstance p) { return 0; }

    /** Stored energy, J (capacitor, inductor, battery). */
    double energy(PartInstance p) { return 0; }

    /**
     * After the solve: own state, heating, limit checks. Returns the heat dissipated (W) for the
     * module's own thermal budget.
     */
    final double read(SchematicContext ctx, Circuit.Solution s, double seconds) {
        PartInstance p = ctx.part;
        if (broken(p)) {
            p.setState(stateBase + 1, cool(p, 0, seconds));
            return elems[0] >= 0 ? heat(s) : 0;
        }
        double w = readLive(ctx, s, seconds);
        int code = limitCheck(ctx, s, w);
        if (hasThermal) {
            double t = cool(p, w, seconds);
            p.setState(stateBase + 1, t);
            if (code == OK && t >= num.get("maxTemperature")) code = OVERHEAT;
        }
        if (code != OK) {
            p.setState(stateBase, code);
            onFailure(p);
        }
        return w;
    }

    private double cool(PartInstance p, double w, double seconds) {
        if (!hasThermal) return PartThermal.AMBIENT_C;
        return PartThermal.step(temperature(p), w, num.get("rth"), num.get("cth"), seconds);
    }

    /** Hook: reset state when the element dies (a vented capacitor holds no charge). */
    void onFailure(PartInstance p) {}

    /** The node pair the voltage limits apply across (collector–emitter for a transistor). */
    int limitNodeB() { return nodeB; }

    int limitCheck(SchematicContext c, Circuit.Solution s, double watts) {
        int b = limitNodeB();
        if (num.containsKey("maxVoltage") && s.voltagePeak(nodeA, b) > c.get(this, "maxVoltage")) return OVERVOLTAGE;
        if (num.containsKey("maxReverseVoltage") && s.voltageMean(nodeA, b) < -c.get(this, "maxReverseVoltage")) return REVERSE;
        if (num.containsKey("maxCurrent") && currentRms(s) > c.get(this, "maxCurrent")) return OVERCURRENT;
        if (num.containsKey("maxPower") && watts > c.get(this, "maxPower")) return OVERPOWER;
        return OK;
    }

    static List<String> netList(String... n) {
        List<String> l = new ArrayList<>();
        for (String s : n) l.add(s);
        return l;
    }
}

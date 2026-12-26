package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.List;

/**
 * The component types a schematic file can use, and the factory that builds them from JSON. Each
 * type documents its properties; every numeric property accepts a bare SI number or a string with
 * prefix + unit ("4.7k", "100uF", "100kV", "3Ah", "15Wh").
 */
public final class SchematicComponents {

    private SchematicComponents() {}

    public static final List<String> TYPES = List.of("resistor", "capacitor", "inductor", "diode", "led",
            "zener", "npn", "pnp", "vsource", "isource", "battery", "switch", "fuse", "transformer");

    static SchematicComponent create(JsonObject o, String where) {
        if (!o.has("id")) throw new SchematicException(where + ": component needs an \"id\"");
        String id = o.get("id").getAsString();
        if (!o.has("type")) throw new SchematicException(where + " (" + id + "): component needs a \"type\"");
        String type = o.get("type").getAsString().toLowerCase(java.util.Locale.ROOT);
        String w = where + " (" + id + ")";
        return switch (type) {
            case "resistor" -> new Resistor(id, two(o, w), o, w);
            case "capacitor" -> new Capacitor(id, two(o, w), o, w);
            case "inductor" -> new Inductor(id, two(o, w), o, w);
            case "diode", "led", "zener" -> new Diode(id, type, two(o, w), o, w);
            case "npn", "pnp" -> new Bjt(id, type, three(o, w, "c", "b", "e"), o, w);
            case "vsource" -> new VSource(id, two(o, w), o, w);
            case "isource" -> new ISource(id, two(o, w), o, w);
            case "battery" -> new Battery(id, two(o, w), o, w);
            case "switch" -> new Switch(id, two(o, w), o, w);
            case "fuse" -> new Fuse(id, two(o, w), o, w);
            case "transformer" -> new Transformer(id, four(o, w), o, w);
            default -> throw new SchematicException(w + ": unknown type \"" + type + "\" (known: " + TYPES + ")");
        };
    }

    // ------------------------------------------------------------------
    // Net shapes
    // ------------------------------------------------------------------

    /** Two-terminal: {@code "between": ["a", "b"]} (first = the + / anode / from side). */
    private static String[] two(JsonObject o, String w) {
        JsonElement b = SchematicComponent.any(o, "between", "nets");
        if (b == null || !b.isJsonArray() || b.getAsJsonArray().size() != 2) {
            throw new SchematicException(w + ": needs \"between\": [\"netA\", \"netB\"]");
        }
        JsonArray a = b.getAsJsonArray();
        return new String[]{a.get(0).getAsString(), a.get(1).getAsString()};
    }

    /** Named terminals, either as top-level keys or {@code "nets": {"c": .., ...}}. */
    private static String[] three(JsonObject o, String w, String... names) {
        JsonObject src = o.has("nets") && o.get("nets").isJsonObject() ? o.getAsJsonObject("nets") : o;
        String[] out = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            if (!src.has(names[i])) {
                throw new SchematicException(w + ": needs terminal \"" + names[i] + "\" (nets " + String.join("/", names) + ")");
            }
            out[i] = src.get(names[i]).getAsString();
        }
        return out;
    }

    /** Transformer: {@code "primary": [p1, p2], "secondary": [s1, s2]}. */
    private static String[] four(JsonObject o, String w) {
        if (!o.has("primary") || !o.has("secondary")) {
            throw new SchematicException(w + ": transformer needs \"primary\": [..] and \"secondary\": [..]");
        }
        JsonArray p = o.getAsJsonArray("primary"), s = o.getAsJsonArray("secondary");
        if (p.size() != 2 || s.size() != 2) throw new SchematicException(w + ": primary/secondary take two nets each");
        return new String[]{p.get(0).getAsString(), p.get(1).getAsString(), s.get(0).getAsString(), s.get(1).getAsString()};
    }

    // ------------------------------------------------------------------
    // Types
    // ------------------------------------------------------------------

    /** {@code resistance} (Ω). */
    static final class Resistor extends SchematicComponent {
        Resistor(String id, String[] nets, JsonObject o, String w) {
            super(id, "resistor", nets, o, w);
            required(o, "resistance", Units.Kind.OHM, w, "r", "R", "value");
        }

        @Override void stampLive(SchematicContext c) {
            elems[0] = c.circuit.addComponent(new Component.Resistor(nodeA, nodeB, c.get(this, "resistance")));
        }
    }

    /**
     * {@code capacitance} (F) — or {@code energy} (J/Wh) at {@code voltage} (V), giving C = 2E/V².
     * Optional {@code esr} (Ω), {@code leakage} (Ω, parallel), {@code initialVoltage} (V). Holds its
     * charge between ticks and while disconnected.
     */
    static final class Capacitor extends SchematicComponent {
        Capacitor(String id, String[] nets, JsonObject o, String w) {
            super(id, "capacitor", nets, o, w);
            JsonElement c = any(o, "capacitance", "c", "C", "value");
            if (c != null) {
                num.put("capacitance", Units.parse(c, Units.Kind.FARAD, w + ".capacitance"));
            } else if (o.has("energy") && o.has("voltage")) {
                double e = Units.parse(o.get("energy"), Units.Kind.JOULE, w + ".energy");
                double v = Units.parse(o.get("voltage"), Units.Kind.VOLT, w + ".voltage");
                if (v == 0) throw new SchematicException(w + ".voltage: must not be 0 to derive capacitance");
                num.put("capacitance", 2 * e / (v * v));
            } else {
                throw new SchematicException(w + ": capacitor needs \"capacitance\", or \"energy\" + \"voltage\"");
            }
            withDefault(o, "esr", Units.Kind.OHM, 0, w);
            withDefault(o, "leakage", Units.Kind.OHM, 0, w);
            withDefault(o, "initialVoltage", Units.Kind.VOLT, 0, w);
        }

        @Override int ownState() { return 1; }

        @Override void initState(PartInstance p) {
            super.initState(p);
            setOwn(p, 0, num.get("initialVoltage"));
        }

        @Override void stampLive(SchematicContext c) {
            double esr = c.get(this, "esr");
            int top = nodeA;
            if (esr > 0) {
                top = c.circuit.newInternalNode();
                elems[1] = c.circuit.addComponent(new Component.Resistor(nodeA, top, esr));
            }
            elems[0] = c.circuit.addComponent(new Component.Capacitor(top, nodeB, c.get(this, "capacitance"), own(c.part, 0)));
            double leak = c.get(this, "leakage");
            if (leak > 0) elems[2] = c.circuit.addComponent(new Component.Resistor(nodeA, nodeB, leak));
        }

        @Override double readLive(SchematicContext c, Circuit.Solution s, double seconds) {
            setOwn(c.part, 0, s.componentFinalState(elems[0]));
            return heat(s);
        }

        @Override void onFailure(PartInstance p) { setOwn(p, 0, 0); }

        @Override double stateReadout(PartInstance p) { return own(p, 0); }

        @Override double energy(PartInstance p) {
            double v = own(p, 0);
            return 0.5 * num.get("capacitance") * v * v;
        }
    }

    /** {@code inductance} (H), optional {@code resistance} (Ω, series), {@code initialCurrent} (A). */
    static final class Inductor extends SchematicComponent {
        Inductor(String id, String[] nets, JsonObject o, String w) {
            super(id, "inductor", nets, o, w);
            required(o, "inductance", Units.Kind.HENRY, w, "l", "L", "value");
            withDefault(o, "resistance", Units.Kind.OHM, 0, w, "r", "dcr");
            withDefault(o, "initialCurrent", Units.Kind.AMP, 0, w);
        }

        @Override int ownState() { return 1; }

        @Override void initState(PartInstance p) {
            super.initState(p);
            setOwn(p, 0, num.get("initialCurrent"));
        }

        @Override void stampLive(SchematicContext c) {
            double r = c.get(this, "resistance");
            int mid = nodeA;
            if (r > 0) {
                mid = c.circuit.newInternalNode();
                elems[1] = c.circuit.addComponent(new Component.Resistor(nodeA, mid, r));
            }
            elems[0] = c.circuit.addComponent(new Component.Inductor(mid, nodeB, c.get(this, "inductance"), own(c.part, 0)));
        }

        @Override double readLive(SchematicContext c, Circuit.Solution s, double seconds) {
            setOwn(c.part, 0, s.componentFinalState(elems[0]));
            return heat(s);
        }

        @Override double stateReadout(PartInstance p) { return own(p, 0); }

        @Override double energy(PartInstance p) {
            double i = own(p, 0);
            return 0.5 * num.get("inductance") * i * i;
        }
    }

    /**
     * Diode / LED / zener, {@code between: [anode, cathode]}. Either {@code saturationCurrent} (A)
     * + {@code emission}, or the knee: {@code vf} (V) at {@code if} (A). Optional {@code resistance}
     * (Ω, series), {@code breakdown} (V, reverse; zener: {@code zenerVoltage}). LED adds
     * {@code color} and {@code nominalCurrent} (brightness 100 %).
     */
    static final class Diode extends SchematicComponent {
        final boolean led;
        final int color;
        /** Light channel (0..3) this LED drives; assigned by the schematic. */
        int channel;

        Diode(String id, String type, String[] nets, JsonObject o, String w) {
            super(id, type, nets, o, w);
            led = type.equals("led");
            double defVf = led ? 2.0 : 0.7, defIf = led ? 0.02 : 0.01, defN = led ? 2.0 : 1.8;
            withDefault(o, "emission", Units.Kind.RATIO, defN, w, "n");
            withDefault(o, "vf", Units.Kind.VOLT, defVf, w, "forwardVoltage");
            withDefault(o, "if", Units.Kind.AMP, defIf, w, "forwardCurrent");
            withDefault(o, "resistance", Units.Kind.OHM, 0, w, "rs");
            JsonElement is = any(o, "saturationCurrent", "is");
            num.put("saturationCurrent", is != null ? Units.parse(is, Units.Kind.AMP, w + ".saturationCurrent") : -1);
            double bvDefault = type.equals("zener") ? Double.NaN : 0;
            JsonElement bv = any(o, "breakdown", "zenerVoltage", "bv");
            if (bv == null && Double.isNaN(bvDefault)) throw new SchematicException(w + ": zener needs \"zenerVoltage\"");
            num.put("breakdown", bv == null ? 0 : Units.parse(bv, Units.Kind.VOLT, w + ".breakdown"));
            withDefault(o, "nominalCurrent", Units.Kind.AMP, num.get("if"), w);
            color = o.has("color") ? SchematicParser.color(o.get("color").getAsString(), w + ".color") : 0xFF3020;
        }

        @Override void stampLive(SchematicContext c) {
            double n = c.get(this, "emission");
            double rs = c.get(this, "resistance");
            double is = c.get(this, "saturationCurrent");
            if (is <= 0) {
                double iF = c.get(this, "if");
                is = Component.ShockleyDiode.saturationFor(c.get(this, "vf") - rs * iF, iF, n);
            }
            // Like vf, the breakdown voltage is quoted AT the rated current "if" (a datasheet zener
            // voltage): place the model's knee so the drop is exactly that there.
            double bv = c.get(this, "breakdown");
            if (bv > 0) bv -= n * Component.VT * Math.log(Math.max(1e-30, c.get(this, "if")) / is);
            int mid = nodeA;
            if (rs > 0) {
                mid = c.circuit.newInternalNode();
                elems[1] = c.circuit.addComponent(new Component.Resistor(nodeA, mid, rs));
            }
            elems[0] = c.circuit.addComponent(new Component.ShockleyDiode(mid, nodeB, is, n,
                    bv > 0 ? bv : Double.POSITIVE_INFINITY));
        }

        double brightness(Circuit.Solution s) {
            if (!led || elems[0] < 0) return 0;
            double nom = num.get("nominalCurrent");
            return nom > 0 ? Math.max(0, s.componentCurrentMean(elems[0])) / nom : 0;
        }
    }

    /**
     * Bipolar transistor, nets {@code c}, {@code b}, {@code e}. {@code beta}, {@code betaReverse},
     * {@code saturationCurrent} (A), {@code baseResistance} (Ω).
     */
    static final class Bjt extends SchematicComponent {
        final boolean pnp;

        Bjt(String id, String type, String[] nets, JsonObject o, String w) {
            super(id, type, nets, o, w);
            pnp = type.equals("pnp");
            withDefault(o, "beta", Units.Kind.RATIO, 100, w, "hfe");
            withDefault(o, "betaReverse", Units.Kind.RATIO, 5, w);
            withDefault(o, "saturationCurrent", Units.Kind.AMP, 1e-14, w, "is");
            withDefault(o, "baseResistance", Units.Kind.OHM, 0, w, "rb");
        }

        @Override void stampLive(SchematicContext c) {
            // nodeA = collector, nodeB = base (nets order c, b, e)
            int col = nodeA, base = nodeB, em = c.node(nets[2]);
            nodeE = em;
            double rb = c.get(this, "baseResistance");
            int bi = base;
            if (rb > 0) {
                bi = c.circuit.newInternalNode();
                elems[1] = c.circuit.addComponent(new Component.Resistor(base, bi, rb));
            }
            elems[0] = c.circuit.addComponent(new Component.Bjt(col, bi, em, pnp,
                    c.get(this, "saturationCurrent"), c.get(this, "beta"), c.get(this, "betaReverse")));
        }

        private int nodeE;

        @Override int limitNodeB() { return nodeE; }
    }

    /**
     * Voltage source, {@code between: [+, −]}: {@code voltage} (V; RMS for a sine), {@code waveform}
     * ("dc" | "sine" | "square"), {@code frequency} (Hz), {@code duty}, {@code phase} (deg),
     * {@code offset} (V), {@code resistance} (Ω, internal).
     */
    static final class VSource extends SchematicComponent {
        static final String[] WAVES = {"dc", "sine", "square"};

        VSource(String id, String[] nets, JsonObject o, String w) {
            super(id, "vsource", nets, o, w);
            required(o, "voltage", Units.Kind.VOLT, w, "v", "V", "value");
            String wave = o.has("waveform") ? o.get("waveform").getAsString().toLowerCase(java.util.Locale.ROOT) : "dc";
            int wi = java.util.Arrays.asList(WAVES).indexOf(wave);
            if (wi < 0) throw new SchematicException(w + ".waveform: one of dc, sine, square");
            num.put("waveform", (double) wi);
            withDefault(o, "frequency", Units.Kind.HERTZ, 50, w, "f");
            withDefault(o, "duty", Units.Kind.RATIO, 0.5, w);
            withDefault(o, "phase", Units.Kind.ANGLE, 0, w);
            withDefault(o, "offset", Units.Kind.VOLT, 0, w);
            withDefault(o, "resistance", Units.Kind.OHM, 0, w, "r");
        }

        Waveform wave(SchematicContext c) {
            double v = c.get(this, "voltage"), f = c.get(this, "frequency");
            return switch ((int) c.get(this, "waveform")) {
                case 1 -> new Waveform(Waveform.Shape.SINE, v, f, 1, c.get(this, "phase"), c.get(this, "offset"));
                case 2 -> new Waveform(Waveform.Shape.SQUARE, v, f, c.get(this, "duty"), c.get(this, "phase"), c.get(this, "offset"));
                default -> Waveform.dc(v + c.get(this, "offset"));
            };
        }

        @Override void stampLive(SchematicContext c) {
            double r = c.get(this, "resistance");
            int top = nodeA;
            if (r > 0) {
                top = c.circuit.newInternalNode();
                elems[1] = c.circuit.addComponent(new Component.Resistor(top, nodeA, r));
            }
            elems[0] = c.circuit.addComponent(new Component.VoltageSource(top, nodeB, wave(c)));
        }

        @Override double readLive(SchematicContext c, Circuit.Solution s, double seconds) {
            return elems[1] >= 0 ? Math.max(0, s.componentPower(elems[1])) : 0;
        }
    }

    /** Current source pushing {@code current} (A) from the first net to the second through itself. */
    static final class ISource extends SchematicComponent {
        ISource(String id, String[] nets, JsonObject o, String w) {
            super(id, "isource", nets, o, w);
            required(o, "current", Units.Kind.AMP, w, "i", "I", "value");
        }

        @Override void stampLive(SchematicContext c) {
            // Flows out of the circuit at net A, through the source, back in at net B — i.e. it
            // drives current INTO net B from outside.
            elems[0] = c.circuit.addComponent(new Component.CurrentSource(nodeA, nodeB,
                    com.electrifiedded.archaiclib.haev.api.ree.Complex.real(c.get(this, "current"))));
        }

        @Override double readLive(SchematicContext c, Circuit.Solution s, double seconds) { return 0; }
    }

    /**
     * Battery, {@code between: [+, −]}: {@code voltage} (V, full), optional {@code emptyVoltage} (V,
     * default = voltage: flat), {@code capacity} (Ah) or {@code energy} (J/Wh) — omit both for an
     * inexhaustible source — {@code resistance} (Ω, internal), {@code charge} (initial state of
     * charge, 0–1 or %), {@code rechargeable} (default true).
     */
    static final class Battery extends SchematicComponent {
        Battery(String id, String[] nets, JsonObject o, String w) {
            super(id, "battery", nets, o, w);
            required(o, "voltage", Units.Kind.VOLT, w, "v", "V", "emf");
            withDefault(o, "emptyVoltage", Units.Kind.VOLT, num.get("voltage"), w);
            double vNom = 0.5 * (num.get("voltage") + num.get("emptyVoltage"));
            if (o.has("capacity")) {
                num.put("capacity", Units.parse(o.get("capacity"), Units.Kind.AMP_HOUR, w + ".capacity"));
            } else if (o.has("energy")) {
                double e = Units.parse(o.get("energy"), Units.Kind.JOULE, w + ".energy");
                num.put("capacity", vNom == 0 ? Double.POSITIVE_INFINITY : e / (vNom * 3600));
            } else {
                num.put("capacity", Double.POSITIVE_INFINITY);
            }
            withDefault(o, "resistance", Units.Kind.OHM, 0, w, "r", "internalResistance");
            withDefault(o, "charge", Units.Kind.RATIO, 1, w, "soc");
            bool(o, "rechargeable", true);
        }

        @Override int ownState() { return 1; }

        @Override void initState(PartInstance p) {
            super.initState(p);
            setOwn(p, 0, num.get("charge"));
        }

        double emf(SchematicContext c) {
            double soc = own(c.part, 0);
            if (soc <= 0) return 0;
            double vf = c.get(this, "voltage"), ve = c.get(this, "emptyVoltage");
            return ve + (vf - ve) * Math.min(1, soc);
        }

        @Override void stampLive(SchematicContext c) {
            double r = c.get(this, "resistance");
            int top = nodeA;
            if (r > 0) {
                top = c.circuit.newInternalNode();
                elems[1] = c.circuit.addComponent(new Component.Resistor(top, nodeA, r));
            }
            elems[0] = c.circuit.addComponent(new Component.VoltageSource(top, nodeB, Waveform.dc(emf(c))));
        }

        @Override double readLive(SchematicContext c, Circuit.Solution s, double seconds) {
            double cap = c.get(this, "capacity");
            double discharge = -s.componentCurrentMean(elems[0]);
            double soc = own(c.part, 0);
            if (Double.isFinite(cap) && cap > 0) {
                if (discharge < 0 && c.get(this, "rechargeable") < 0.5) discharge = 0;
                soc -= discharge * seconds / (3600 * cap);
                setOwn(c.part, 0, Math.max(0, Math.min(1, soc)));
            }
            return elems[1] >= 0 ? Math.max(0, s.componentPower(elems[1])) : 0;
        }

        @Override double stateReadout(PartInstance p) { return 100 * own(p, 0); }

        @Override double energy(PartInstance p) {
            double cap = num.get("capacity");
            if (!Double.isFinite(cap)) return Double.POSITIVE_INFINITY;
            return own(p, 0) * cap * 3600 * 0.5 * (num.get("voltage") + num.get("emptyVoltage"));
        }
    }

    /** Switch: {@code closed} (bool), {@code resistance} (Ω, closed; default 0 = ideal). */
    static final class Switch extends SchematicComponent {
        Switch(String id, String[] nets, JsonObject o, String w) {
            super(id, "switch", nets, o, w);
            bool(o, "closed", true);
            withDefault(o, "resistance", Units.Kind.OHM, 0, w, "r");
        }

        @Override void stampLive(SchematicContext c) {
            boolean closed = c.def.toggleTarget() == this ? c.part.toggled() : c.get(this, "closed") >= 0.5;
            if (!closed) return;
            elems[0] = c.circuit.addComponent(new Component.Resistor(nodeA, nodeB, c.get(this, "resistance")));
        }
    }

    /**
     * Fuse: {@code tripCurrent} (A, RMS), optional {@code tripTime} (s of sustained overload, default
     * 0 = the first window over the limit), {@code resistance} (Ω).
     */
    static final class Fuse extends SchematicComponent {
        Fuse(String id, String[] nets, JsonObject o, String w) {
            super(id, "fuse", nets, o, w);
            required(o, "tripCurrent", Units.Kind.AMP, w, "rating", "current");
            withDefault(o, "tripTime", Units.Kind.SECOND, 0, w);
            withDefault(o, "resistance", Units.Kind.OHM, 0, w, "r");
        }

        @Override int ownState() { return 1; } // accumulated overload seconds

        @Override void stampLive(SchematicContext c) {
            elems[0] = c.circuit.addComponent(new Component.Resistor(nodeA, nodeB, c.get(this, "resistance")));
        }

        @Override double readLive(SchematicContext c, Circuit.Solution s, double seconds) {
            double over = currentRms(s) > c.get(this, "tripCurrent") ? own(c.part, 0) + seconds : 0;
            setOwn(c.part, 0, over);
            return heat(s);
        }

        @Override int limitCheck(SchematicContext c, Circuit.Solution s, double watts) {
            double over = own(c.part, 0);
            if (over > 0 && over >= c.get(this, "tripTime") - 1e-9) return BLOWN;
            return super.limitCheck(c, s, watts);
        }

        @Override void onFailure(PartInstance p) { setOwn(p, 0, 0); }
    }

    /**
     * Two coupled windings: {@code primary: [p1, p2]}, {@code secondary: [s1, s2]},
     * {@code inductance} (H, primary), {@code ratio} (Ns/Np) or {@code secondaryInductance} (H),
     * {@code coupling} (k, default 0.999), {@code primaryResistance}/{@code secondaryResistance} (Ω).
     * Transforms AC by the turns ratio; passes no DC.
     */
    static final class Transformer extends SchematicComponent {
        Transformer(String id, String[] nets, JsonObject o, String w) {
            super(id, "transformer", nets, o, w);
            required(o, "inductance", Units.Kind.HENRY, w, "primaryInductance", "l1");
            if (o.has("secondaryInductance")) {
                num.put("secondaryInductance", Units.parse(o.get("secondaryInductance"), Units.Kind.HENRY, w + ".secondaryInductance"));
            } else {
                double ratio = o.has("ratio") ? Units.parse(o.get("ratio"), Units.Kind.RATIO, w + ".ratio") : 1;
                num.put("secondaryInductance", num.get("inductance") * ratio * ratio);
            }
            withDefault(o, "coupling", Units.Kind.RATIO, 0.999, w, "k");
            withDefault(o, "primaryResistance", Units.Kind.OHM, 0, w);
            withDefault(o, "secondaryResistance", Units.Kind.OHM, 0, w);
        }

        @Override int ownState() { return 2; }

        @Override void stampLive(SchematicContext c) {
            int core = 0x40000000 | ((c.part.id() * 64 + index) & 0x3FFFFFFF);
            double k = c.get(this, "coupling");
            elems[0] = c.circuit.addComponent(new Component.WindingBranch(nodeA, nodeB,
                    c.get(this, "primaryResistance"), c.get(this, "inductance"), core, own(c.part, 0), k));
            elems[1] = c.circuit.addComponent(new Component.WindingBranch(c.node(nets[2]), c.node(nets[3]),
                    c.get(this, "secondaryResistance"), c.get(this, "secondaryInductance"), core, own(c.part, 1), k));
        }

        @Override double readLive(SchematicContext c, Circuit.Solution s, double seconds) {
            setOwn(c.part, 0, s.componentFinalState(elems[0]));
            setOwn(c.part, 1, s.componentFinalState(elems[1]));
            // Only copper loss heats: winding power includes reactive exchange that averages out.
            double r1 = c.get(this, "primaryResistance"), r2 = c.get(this, "secondaryResistance");
            double i1 = s.componentCurrentRms(elems[0]), i2 = s.componentCurrentRms(elems[1]);
            return i1 * i1 * r1 + i2 * i2 * r2;
        }
    }
}

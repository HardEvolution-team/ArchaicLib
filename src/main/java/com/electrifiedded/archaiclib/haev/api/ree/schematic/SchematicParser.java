package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartParam;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns schematic JSON into {@link SchematicPart}s. A file holds one schematic object, an array of
 * them, or {@code {"schematics": [...]}}; {@code //} comments are allowed. See
 * {@code README_schematics.md} (shipped next to the example files) for the full format.
 *
 * <p>Validation is about <em>geometry and wiring</em> only (pins that would short, nets that don't
 * exist, missing values) — physical values are never rejected for being unrealistic.
 */
public final class SchematicParser {

    private static final Pattern ID = Pattern.compile("[a-z0-9_]+");

    private SchematicParser() {}

    /** Parse every schematic in {@code text}. Throws on the first error (message names file + spot). */
    public static List<SchematicPart> parseAll(String text, String file) {
        JsonElement root;
        try {
            JsonReader r = new JsonReader(new StringReader(text));
            r.setLenient(true);
            root = new JsonParser().parse(r);
        } catch (Exception ex) {
            throw new SchematicException(file + ": invalid JSON: " + ex.getMessage());
        }
        List<JsonObject> objs = new ArrayList<>();
        if (root.isJsonArray()) {
            for (JsonElement e : root.getAsJsonArray()) objs.add(e.getAsJsonObject());
        } else if (root.isJsonObject() && root.getAsJsonObject().has("schematics")) {
            for (JsonElement e : root.getAsJsonObject().getAsJsonArray("schematics")) objs.add(e.getAsJsonObject());
        } else if (root.isJsonObject()) {
            objs.add(root.getAsJsonObject());
        } else {
            throw new SchematicException(file + ": expected a schematic object or an array of them");
        }
        List<SchematicPart> out = new ArrayList<>();
        for (JsonObject o : objs) out.add(parse(o, file));
        return out;
    }

    /** Parse one schematic object. The stored source is exactly this object (for client sync). */
    public static SchematicPart parse(JsonObject o, String file) {
        if (!o.has("id")) throw new SchematicException(file + ": schematic needs an \"id\"");
        String id = o.get("id").getAsString();
        if (!ID.matcher(id).matches()) {
            throw new SchematicException(file + ": id \"" + id + "\" may only use a-z, 0-9 and _");
        }
        String w = file + " [" + id + "]";
        String name = o.has("name") ? o.get("name").getAsString() : id;
        List<String> description = new ArrayList<>();
        if (o.has("description")) {
            JsonElement d = o.get("description");
            if (d.isJsonArray()) for (JsonElement e : d.getAsJsonArray()) description.add(e.getAsString());
            else description.add(d.getAsString());
        }

        // ---- pins ----
        if (!o.has("pins") || o.getAsJsonArray("pins").size() == 0) {
            throw new SchematicException(w + ": needs at least one entry in \"pins\"");
        }
        List<PartDefinition.Pin> pins = new ArrayList<>();
        Set<String> pinNames = new HashSet<>();
        for (JsonElement e : o.getAsJsonArray("pins")) {
            JsonObject p = e.getAsJsonObject();
            String pn = p.get("name").getAsString();
            if (!pinNames.add(pn)) throw new SchematicException(w + ": duplicate pin \"" + pn + "\"");
            int[] at = cell(p.get("at"), w + ".pins." + pn + ".at");
            if (at[2] != 0) throw new SchematicException(w + ".pins." + pn + ": pins sit in the wire layer (z = 0)");
            Polarity pol = null;
            if (p.has("polarity")) {
                String s = p.get("polarity").getAsString();
                pol = s.equals("+") ? Polarity.POSITIVE : s.equals("-") ? Polarity.NEGATIVE : null;
            }
            pins.add(new PartDefinition.Pin(pn, at, pol));
        }
        for (int i = 0; i < pins.size(); i++) {
            for (int j = i + 1; j < pins.size(); j++) {
                int[] a = pins.get(i).cell(), b = pins.get(j).cell();
                int d = Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
                if (d == 0) throw new SchematicException(w + ": pins " + pins.get(i).name() + " and " + pins.get(j).name() + " share a cell");
                if (d == 1) {
                    throw new SchematicException(w + ": pins " + pins.get(i).name() + " and " + pins.get(j).name()
                            + " touch — they would short together; leave at least one cell between pins");
                }
            }
        }

        // ---- body ----
        List<int[]> body = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        for (PartDefinition.Pin p : pins) used.add(key(p.cell()));
        if (o.has("body")) {
            JsonElement b = o.get("body");
            if (b.isJsonObject()) {
                int[] from = cell(b.getAsJsonObject().get("from"), w + ".body.from");
                int[] to = cell(b.getAsJsonObject().get("to"), w + ".body.to");
                for (int x = Math.min(from[0], to[0]); x <= Math.max(from[0], to[0]); x++)
                    for (int y = Math.min(from[1], to[1]); y <= Math.max(from[1], to[1]); y++)
                        for (int z = Math.min(from[2], to[2]); z <= Math.max(from[2], to[2]); z++)
                            addBody(body, used, new int[]{x, y, z}, w, true);
            } else {
                for (JsonElement e : b.getAsJsonArray()) addBody(body, used, cell(e, w + ".body"), w, false);
            }
        } else {
            // Default: the rectangle spanned by the pins (z = 0), minus the pins themselves.
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y0 = Integer.MAX_VALUE, y1 = Integer.MIN_VALUE;
            for (PartDefinition.Pin p : pins) {
                x0 = Math.min(x0, p.cell()[0]); x1 = Math.max(x1, p.cell()[0]);
                y0 = Math.min(y0, p.cell()[1]); y1 = Math.max(y1, p.cell()[1]);
            }
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) addBody(body, used, new int[]{x, y, 0}, w, true);
        }
        if (body.isEmpty()) {
            throw new SchematicException(w + ": the part has no body — add \"body\" cells (the part is clicked by its body)");
        }
        for (int[] c : body) {
            for (int k = 0; k < 3; k++) {
                if (Math.abs(c[k]) > 32) throw new SchematicException(w + ": body cell " + java.util.Arrays.toString(c) + " is too far (max 32 px)");
            }
        }

        // ---- components ----
        if (!o.has("components")) throw new SchematicException(w + ": needs \"components\"");
        List<SchematicComponent> comps = new ArrayList<>();
        Map<String, SchematicComponent> byId = new HashMap<>();
        JsonArray arr = o.getAsJsonArray("components");
        for (int i = 0; i < arr.size(); i++) {
            SchematicComponent c = SchematicComponents.create(arr.get(i).getAsJsonObject(), w + ".components[" + i + "]");
            if (byId.put(c.id, c) != null) throw new SchematicException(w + ": duplicate component id \"" + c.id + "\"");
            comps.add(c);
        }
        // Net sanity: every pin should be used; an internal net used once is a dangling lead.
        Map<String, Integer> netUse = new HashMap<>();
        for (SchematicComponent c : comps) for (String n : c.nets) netUse.merge(n, 1, Integer::sum);
        for (String pn : pinNames) {
            if (!netUse.containsKey(pn)) throw new SchematicException(w + ": pin \"" + pn + "\" isn't connected to any component");
        }

        // ---- controls ----
        List<SchematicPart.Control> controls = new ArrayList<>();
        if (o.has("controls")) {
            JsonArray ca = o.getAsJsonArray("controls");
            for (int i = 0; i < ca.size(); i++) controls.add(control(ca.get(i).getAsJsonObject(), byId, w + ".controls[" + i + "]"));
        }

        // ---- readouts ----
        List<SchematicPart.Readout> readouts = new ArrayList<>();
        if (o.has("readouts")) {
            JsonArray ra = o.getAsJsonArray("readouts");
            if (ra.size() > com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance.MAX_EXTRAS) {
                throw new SchematicException(w + ": at most " + com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance.MAX_EXTRAS + " readouts");
            }
            for (int i = 0; i < ra.size(); i++) readouts.add(readout(ra.get(i).getAsJsonObject(), byId, w + ".readouts[" + i + "]"));
        }

        // ---- main display ----
        String[] dv = null;
        SchematicComponent dc = null;
        JsonObject disp = o.has("display") ? o.getAsJsonObject("display") : new JsonObject();
        if (disp.has("voltage")) {
            JsonArray a = disp.getAsJsonArray("voltage");
            dv = new String[]{a.get(0).getAsString(), a.get(1).getAsString()};
        } else if (pins.size() >= 2) {
            dv = new String[]{pins.get(0).name(), pins.get(1).name()};
        }
        if (disp.has("current")) {
            dc = byId.get(disp.get("current").getAsString());
            if (dc == null) throw new SchematicException(w + ".display.current: no component \"" + disp.get("current").getAsString() + "\"");
        } else {
            String first = pins.get(0).name();
            for (SchematicComponent c : comps) {
                if (java.util.Arrays.asList(c.nets).contains(first)) { dc = c; break; }
            }
        }

        // ---- module thermal (optional) ----
        double rth = 0, cth = 0, maxT = Double.POSITIVE_INFINITY;
        if (o.has("thermal")) {
            JsonObject t = o.getAsJsonObject("thermal");
            rth = Units.parse(t.get("rth"), Units.Kind.KELVIN_PER_WATT, w + ".thermal.rth");
            cth = Units.parse(t.get("cth"), Units.Kind.JOULE_PER_KELVIN, w + ".thermal.cth");
            if (t.has("maxTemperature")) maxT = Units.parse(t.get("maxTemperature"), Units.Kind.CELSIUS, w + ".thermal.maxTemperature");
        }

        // ---- toggle ----
        SchematicComponent toggle = null;
        if (o.has("toggle")) {
            toggle = byId.get(o.get("toggle").getAsString());
            if (!(toggle instanceof SchematicComponents.Switch)) {
                throw new SchematicException(w + ".toggle: must name a switch component");
            }
        }

        // ---- model ----
        int color = o.has("color") ? color(o.get("color").getAsString(), w + ".color") : 0x3A3F47;
        List<SchematicPart.BoxSpec> model = new ArrayList<>();
        if (o.has("model")) {
            JsonArray ma = o.getAsJsonArray("model");
            for (int i = 0; i < ma.size(); i++) {
                JsonObject b = ma.get(i).getAsJsonObject();
                String bw = w + ".model[" + i + "]";
                double[] from = vec(b.get("from"), bw + ".from"), to = vec(b.get("to"), bw + ".to");
                int c = b.has("color") ? color(b.get("color").getAsString(), bw + ".color") : color;
                int lit = b.has("lit") ? color(b.get("lit").getAsString(), bw + ".lit") : -1;
                int channel = -1;
                if (b.has("litBy")) {
                    String led = b.get("litBy").getAsString();
                    int ch = 0;
                    boolean found = false;
                    for (SchematicComponent sc : comps) {
                        if (sc instanceof SchematicComponents.Diode d && d.led) {
                            if (sc.id.equals(led)) { found = true; break; }
                            ch++;
                        }
                    }
                    if (!found) throw new SchematicException(bw + ".litBy: no LED \"" + led + "\"");
                    channel = Math.min(com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual.GLOW_CHANNELS - 1, ch);
                    if (lit < 0) {
                        for (SchematicComponent sc : comps) {
                            if (sc.id.equals(led)) lit = ((SchematicComponents.Diode) sc).color;
                        }
                    }
                }
                model.add(new SchematicPart.BoxSpec(from, to, c, lit, channel));
            }
        } else {
            defaultModel(model, pins, body, color, comps);
        }

        return new SchematicPart(id, name, o.toString(), description, pins, body, model, comps, controls,
                readouts, dv, dc, rth, cth, maxT, toggle);
    }

    // ------------------------------------------------------------------

    private static SchematicPart.Control control(JsonObject c, Map<String, SchematicComponent> byId, String w) {
        String compId = str(c, "component", w);
        SchematicComponent comp = byId.get(compId);
        if (comp == null) throw new SchematicException(w + ": no component \"" + compId + "\"");
        String key = str(c, "property", w);
        if (!comp.properties().contains(key)) {
            throw new SchematicException(w + ": " + comp.type + " \"" + compId + "\" has no property \"" + key
                    + "\" (has " + comp.properties() + ")");
        }
        String label = c.has("label") ? c.get("label").getAsString() : compId + " " + key;
        double current = comp.num.get(key);
        if (c.has("options")) {
            JsonArray opts = c.getAsJsonArray("options");
            String[] labels = new String[opts.size()];
            double[] values = new double[opts.size()];
            int def = 0;
            for (int i = 0; i < opts.size(); i++) {
                JsonObject opt = opts.get(i).getAsJsonObject();
                labels[i] = opt.has("label") ? opt.get("label").getAsString() : opt.get("value").toString();
                JsonElement val = opt.get("value");
                values[i] = val.isJsonPrimitive() && val.getAsJsonPrimitive().isBoolean() ? (val.getAsBoolean() ? 1 : 0)
                        : Units.parse(val, kindOf(key), w + ".options[" + i + "].value");
                if (values[i] == current) def = i;
            }
            return new SchematicPart.Control(comp, key, PartParam.choice(key, label, def, labels), values);
        }
        if (key.equals("closed") || key.equals("rechargeable")) {
            return new SchematicPart.Control(comp, key,
                    PartParam.choice(key, label, current >= 0.5 ? 1 : 0, "Off", "On"), new double[]{0, 1});
        }
        if (key.equals("waveform")) {
            return new SchematicPart.Control(comp, key,
                    PartParam.choice(key, label, (int) current, "DC", "Sine", "Square"), new double[]{0, 1, 2});
        }
        String unit = c.has("unit") ? c.get("unit").getAsString() : unitOf(key);
        double min = c.has("min") ? Units.parse(c.get("min"), kindOf(key), w + ".min") : -1e300;
        double max = c.has("max") ? Units.parse(c.get("max"), kindOf(key), w + ".max") : 1e300;
        String mode = c.has("step") && c.get("step").isJsonPrimitive() && !c.get("step").getAsJsonPrimitive().isString()
                ? "linear" : c.has("series") ? c.get("series").getAsString().toUpperCase(java.util.Locale.ROOT) : "E12";
        if (c.has("step")) {
            double step = Units.parse(c.get("step"), kindOf(key), w + ".step");
            return new SchematicPart.Control(comp, key, PartParam.linear(key, label, unit, step, min, max, current), null);
        }
        double[] series = switch (mode) {
            case "E6" -> PartParam.E6;
            case "E24" -> PartParam.E24;
            case "DECADE" -> PartParam.DECADE;
            default -> PartParam.E12;
        };
        return new SchematicPart.Control(comp, key,
                PartParam.series(key, label, unit, series, Math.max(min, 1e-300), max, current), null);
    }

    private static SchematicPart.Readout readout(JsonObject r, Map<String, SchematicComponent> byId, String w) {
        String label = str(r, "label", w);
        String unit = r.has("unit") ? r.get("unit").getAsString() : null;
        if (r.has("nets")) {
            JsonArray n = r.getAsJsonArray("nets");
            String q = r.has("quantity") ? r.get("quantity").getAsString() : "voltage";
            if (!List.of("voltage", "mean", "peak").contains(q)) {
                throw new SchematicException(w + ".quantity: net readouts are voltage | mean | peak");
            }
            return new SchematicPart.Readout(label, unit == null ? "V" : unit, null, q,
                    n.get(0).getAsString(), n.get(1).getAsString());
        }
        String compId = str(r, "component", w);
        SchematicComponent comp = byId.get(compId);
        if (comp == null) throw new SchematicException(w + ": no component \"" + compId + "\"");
        String q = r.has("quantity") ? r.get("quantity").getAsString() : "current";
        String defUnit = switch (q) {
            case "current" -> "A";
            case "power" -> "W";
            case "temperature" -> "°C";
            case "energy" -> "J";
            case "brightness" -> "%";
            case "voltage" -> "V";
            case "state", "charge", "soc" -> comp instanceof SchematicComponents.Battery ? "%"
                    : comp instanceof SchematicComponents.Inductor ? "A" : "V";
            default -> throw new SchematicException(w + ".quantity: one of current, voltage, power, temperature, state, energy, brightness");
        };
        return new SchematicPart.Readout(label, unit == null ? defUnit : unit, comp, q, null, null);
    }

    private static Units.Kind kindOf(String key) {
        String k = key.toLowerCase(java.util.Locale.ROOT);
        if (k.contains("resistance") || k.equals("esr") || k.equals("leakage")) return Units.Kind.OHM;
        if (k.contains("capacitance")) return Units.Kind.FARAD;
        if (k.contains("inductance")) return Units.Kind.HENRY;
        if (k.contains("voltage") || k.equals("vf") || k.equals("breakdown") || k.equals("offset")) return Units.Kind.VOLT;
        if (k.contains("current") || k.equals("if")) return Units.Kind.AMP;
        if (k.contains("power")) return Units.Kind.WATT;
        if (k.equals("frequency")) return Units.Kind.HERTZ;
        if (k.equals("phase")) return Units.Kind.ANGLE;
        if (k.equals("capacity")) return Units.Kind.AMP_HOUR;
        if (k.equals("triptime")) return Units.Kind.SECOND;
        return Units.Kind.RATIO;
    }

    private static String unitOf(String key) {
        return switch (kindOf(key)) {
            case OHM -> "Ω";
            case FARAD -> "F";
            case HENRY -> "H";
            case VOLT -> "V";
            case AMP -> "A";
            case WATT -> "W";
            case HERTZ -> "Hz";
            case AMP_HOUR -> "Ah";
            case SECOND -> "s";
            default -> "";
        };
    }

    /** Leads from each pin to the nearest body cell, plus a box per body cell. */
    private static void defaultModel(List<SchematicPart.BoxSpec> model, List<PartDefinition.Pin> pins,
                                     List<int[]> body, int color, List<SchematicComponent> comps) {
        int lead = 0xB9BDC2;
        for (int[] c : body) {
            double in = 0.06;
            model.add(new SchematicPart.BoxSpec(new double[]{c[0] + in, c[1] + in, c[2] + (c[2] == 0 ? 0.02 : 0)},
                    new double[]{c[0] + 1 - in, c[1] + 1 - in, c[2] + 1 - in}, color, -1, -1));
        }
        // One lens per LED on top of successive body cells, each glowing with its own LED.
        List<int[]> tops = new ArrayList<>(body);
        tops.sort((a, b) -> a[2] != b[2] ? Integer.compare(b[2], a[2]) : Integer.compare(a[0], b[0]));
        int ch = 0;
        for (SchematicComponent sc : comps) {
            if (!(sc instanceof SchematicComponents.Diode d) || !d.led) continue;
            int[] top = tops.get(Math.min(ch, tops.size() - 1));
            model.add(new SchematicPart.BoxSpec(new double[]{top[0] + 0.2, top[1] + 0.2, top[2] + 0.94},
                    new double[]{top[0] + 0.8, top[1] + 0.8, top[2] + 1.3},
                    com.electrifiedded.archaiclib.haev.api.ree.part.PartModel.mix(d.color, 0x1A1A1A, 0.6), d.color,
                    Math.min(com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual.GLOW_CHANNELS - 1, ch)));
            ch++;
        }
        for (PartDefinition.Pin p : pins) {
            int[] pc = p.cell();
            int[] best = null;
            int bestD = Integer.MAX_VALUE;
            for (int[] c : body) {
                int d = Math.abs(c[0] - pc[0]) + Math.abs(c[1] - pc[1]) + Math.abs(c[2] - pc[2]);
                if (d < bestD) { bestD = d; best = c; }
            }
            if (best == null || bestD != 1) continue; // not adjacent: the author draws their own leads
            double h = 0.11;
            double[] a = {pc[0] + 0.5 - h, pc[1] + 0.5 - h, pc[2] + 0.5 - h};
            double[] b = {pc[0] + 0.5 + h, pc[1] + 0.5 + h, pc[2] + 0.5 + h};
            for (int k = 0; k < 3; k++) {
                int d = best[k] - pc[k];
                if (d > 0) b[k] = pc[k] + 1.06;
                if (d < 0) a[k] = pc[k] - 0.06;
            }
            model.add(new SchematicPart.BoxSpec(a, b, lead, -1, -1));
        }
    }

    // ------------------------------------------------------------------

    private static void addBody(List<int[]> body, Set<Long> used, int[] c, String w, boolean skipPins) {
        long k = key(c);
        if (used.contains(k)) {
            if (skipPins) return;
            throw new SchematicException(w + ": body cell " + java.util.Arrays.toString(c) + " overlaps a pin or another body cell");
        }
        used.add(k);
        body.add(c);
    }

    private static long key(int[] c) {
        return ((long) (c[0] & 0xFFFF) << 32) | ((long) (c[1] & 0xFFFF) << 16) | (c[2] & 0xFFFF);
    }

    private static int[] cell(JsonElement e, String w) {
        if (e == null || !e.isJsonArray()) throw new SchematicException(w + ": expected [x, y] or [x, y, z]");
        JsonArray a = e.getAsJsonArray();
        if (a.size() < 2 || a.size() > 3) throw new SchematicException(w + ": expected [x, y] or [x, y, z]");
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.size() == 3 ? a.get(2).getAsInt() : 0};
    }

    private static double[] vec(JsonElement e, String w) {
        if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() != 3) throw new SchematicException(w + ": expected [x, y, z]");
        JsonArray a = e.getAsJsonArray();
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    private static String str(JsonObject o, String key, String w) {
        if (!o.has(key)) throw new SchematicException(w + ": needs \"" + key + "\"");
        return o.get(key).getAsString();
    }

    /** "#RRGGBB", "RRGGBB" or a few names. */
    public static int color(String s, String w) {
        String t = s.trim().toLowerCase(java.util.Locale.ROOT);
        switch (t) {
            case "red": return 0xFF2A1A;
            case "green": return 0x33FF3A;
            case "blue": return 0x2A6BFF;
            case "yellow": return 0xFFD21A;
            case "white": return 0xF4F6FF;
            case "orange": return 0xFF8C1A;
            case "purple": return 0xB040FF;
            default: break;
        }
        if (t.startsWith("#")) t = t.substring(1);
        if (!t.matches("[0-9a-f]{6}")) throw new SchematicException(w + ": colour \"" + s + "\" should be #RRGGBB");
        return Integer.parseInt(t, 16);
    }
}

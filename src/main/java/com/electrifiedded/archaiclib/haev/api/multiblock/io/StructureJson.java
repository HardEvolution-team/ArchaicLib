package com.electrifiedded.archaiclib.haev.api.multiblock.io;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Map;

/**
 * Reads/writes the JSON structure format (requirement §2.2). Uses gson, which already ships
 * inside Minecraft — no new dependency. Format:
 *
 * <pre>{@code
 * {
 *   "size": {"x":..,"y":..,"z":..},
 *   "controllerOffset": {"x":..,"y":..,"z":..},
 *   "aisles": [ ["XXX","XCX","XXX"], ... ],
 *   "legend": { "X": {"type":"exact","block":"..","properties":{..}}, .. },
 *   "ports":  [ {"pos":{"x":..,"y":..,"z":..},"role":"energy_input"}, .. ]
 * }
 * }</pre>
 */
public final class StructureJson {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private StructureJson() {}

    public static String write(CapturedStructure s) {
        JsonObject root = new JsonObject();
        root.add("size", xyz(s.sizeX, s.sizeY, s.sizeZ));
        root.add("controllerOffset", xyz(0, 0, 0)); // controller is the origin by construction
        root.addProperty("controllerSymbol", String.valueOf(s.controllerSymbol));

        JsonArray aisles = new JsonArray();
        for (String[] slice : s.aisleStrings()) {
            JsonArray rows = new JsonArray();
            for (String row : slice) rows.add(row);
            aisles.add(rows);
        }
        root.add("aisles", aisles);

        JsonObject legend = new JsonObject();
        for (Map.Entry<Character, CapturedStructure.Legend> e : s.legend.entrySet()) {
            CapturedStructure.Legend l = e.getValue();
            JsonObject o = new JsonObject();
            o.addProperty("type", l.type.name().toLowerCase());
            if (l.block != null) o.addProperty("block", l.block);
            if (l.tag != null) o.addProperty("tag", l.tag);
            if (l.capability != null) o.addProperty("capability", l.capability);
            if (!l.properties.isEmpty()) {
                JsonObject props = new JsonObject();
                for (Map.Entry<String, String> p : l.properties.entrySet()) props.addProperty(p.getKey(), p.getValue());
                o.add("properties", props);
            }
            legend.add(String.valueOf(e.getKey()), o);
        }
        root.add("legend", legend);

        JsonArray ports = new JsonArray();
        for (CapturedStructure.PortSpec port : s.ports) {
            JsonObject o = new JsonObject();
            o.add("pos", xyz(port.x, port.y, port.z));
            o.addProperty("role", port.role);
            ports.add(o);
        }
        root.add("ports", ports);

        return GSON.toJson(root);
    }

    public static CapturedStructure read(String json) {
        JsonObject root = new JsonParser().parse(json).getAsJsonObject();
        CapturedStructure s = new CapturedStructure();

        JsonObject size = root.getAsJsonObject("size");
        s.sizeX = size.get("x").getAsInt();
        s.sizeY = size.get("y").getAsInt();
        s.sizeZ = size.get("z").getAsInt();
        if (root.has("controllerSymbol")) {
            s.controllerSymbol = root.get("controllerSymbol").getAsString().charAt(0);
        }

        JsonArray aisles = root.getAsJsonArray("aisles");
        s.aisles = new char[aisles.size()][][];
        for (int z = 0; z < aisles.size(); z++) {
            JsonArray rows = aisles.get(z).getAsJsonArray();
            s.aisles[z] = new char[rows.size()][];
            for (int r = 0; r < rows.size(); r++) {
                s.aisles[z][r] = rows.get(r).getAsString().toCharArray();
            }
        }

        JsonObject legend = root.getAsJsonObject("legend");
        for (Map.Entry<String, com.google.gson.JsonElement> e : legend.entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            CapturedStructure.Legend l = new CapturedStructure.Legend();
            l.type = CapturedStructure.Type.valueOf(o.get("type").getAsString().toUpperCase());
            if (o.has("block")) l.block = o.get("block").getAsString();
            if (o.has("tag")) l.tag = o.get("tag").getAsString();
            if (o.has("capability")) l.capability = o.get("capability").getAsString();
            if (o.has("properties")) {
                JsonObject props = o.getAsJsonObject("properties");
                for (Map.Entry<String, com.google.gson.JsonElement> p : props.entrySet()) {
                    l.properties.put(p.getKey(), p.getValue().getAsString());
                }
            }
            s.legend.put(e.getKey().charAt(0), l);
        }

        if (root.has("ports")) {
            for (com.google.gson.JsonElement el : root.getAsJsonArray("ports")) {
                JsonObject o = el.getAsJsonObject();
                JsonObject p = o.getAsJsonObject("pos");
                s.ports.add(new CapturedStructure.PortSpec(
                        p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt(),
                        o.get("role").getAsString()));
            }
        }
        return s;
    }

    private static JsonObject xyz(int x, int y, int z) {
        JsonObject o = new JsonObject();
        o.addProperty("x", x); o.addProperty("y", y); o.addProperty("z", z);
        return o;
    }
}

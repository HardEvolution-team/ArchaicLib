package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;

import java.util.HashMap;
import java.util.Map;

/** Per-solve context while a schematic stamps/reads: net → circuit node, control overrides. */
final class SchematicContext {

    final SchematicPart def;
    final PartInstance part;
    final Circuit circuit;
    private final Map<String, Integer> nodes = new HashMap<>();

    SchematicContext(SchematicPart def, PartInstance part, Circuit circuit, Map<String, Integer> pinNodes) {
        this.def = def;
        this.part = part;
        this.circuit = circuit;
        if (pinNodes != null) nodes.putAll(pinNodes);
    }

    /** Circuit node of a net: a pin's terminal node, or a lazily-allocated internal node. */
    int node(String net) {
        Integer n = nodes.get(net);
        if (n != null) return n;
        if (circuit == null) return 0;
        int fresh = circuit.newInternalNode();
        nodes.put(net, fresh);
        return fresh;
    }

    boolean hasNet(String net) { return nodes.containsKey(net); }

    /** A component property, with any GUI control bound to it taking precedence. */
    double get(SchematicComponent c, String key) {
        int ctl = def.controlFor(c, key);
        if (ctl >= 0) return def.controlValue(part, ctl);
        Double v = c.num.get(key);
        return v == null ? 0 : v;
    }
}

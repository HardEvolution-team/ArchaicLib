package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartModel;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartParam;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual;

import java.util.List;
import java.util.Map;

/**
 * A fast-blow glass fuse. Its thin element has a real (small) resistance and almost no thermal mass,
 * so it follows I²t: at rated current it runs warm indefinitely, at ~2× it blows within about a
 * second, a dead short blows it instantly — protecting the wires and parts behind it.
 */
public final class FusePart extends PartDefinition {

    static final double[] RATING_A = {0.1, 0.25, 0.5, 1, 2, 3.15, 5, 10};

    FusePart() { super("fuse", "Fuse"); }

    @Override public List<Pin> pins() { return List.of(new Pin("a", 0, 0, 0), new Pin("b", 3, 0, 0)); }

    @Override public List<int[]> bodyCells() { return List.of(new int[]{1, 0, 0}, new int[]{2, 0, 0}); }

    @Override
    public List<PartParam> params() {
        return List.of(PartParam.choice("i", "Rating", 3,
                "100 mA", "250 mA", "500 mA", "1 A", "2 A", "3.15 A", "5 A", "10 A"));
    }

    private static double rated(PartInstance p) { return RATING_A[(int) p.param(0)]; }

    static double resistance(double ratedA) { return 0.06 / Math.pow(ratedA, 1.1); }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        if (p.burned()) return; // blown: open
        p.setComp(0, c.addComponent(new Component.Resistor(ReeParts.node(n, "a"), ReeParts.node(n, "b"),
                resistance(rated(p)))));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int a = ReeParts.node(n, "a"), b = ReeParts.node(n, "b");
        if (p.comp(0) < 0) { p.setReadout(s.voltageAcross(a, b), 0, 0); return; }
        p.setReadout(s.voltageAcross(a, b), s.componentCurrentRms(p.comp(0)), s.componentPower(p.comp(0)));
    }

    // Element at rated current: ~150 °C; melts at 420 °C → blows above ~1.75× rating.
    @Override public double thermalResistance(PartInstance p) {
        double i = rated(p);
        return 130.0 / (i * i * resistance(i));
    }
    @Override public double thermalCapacity(PartInstance p) { return 0.3 / thermalResistance(p); }
    @Override public double failTemperature(PartInstance p) { return 420; }
    @Override public String failureDescription(PartInstance p) { return "blown"; }

    @Override
    public PartModel model(PartVisual v) {
        PartModel m = new PartModel();
        m.lead(0, 1.05, ReeParts.LEAD).lead(3, 2.95, ReeParts.LEAD);
        m.box(1.05, 0.15, 0.15, 1.32, 0.85, 0.85, 0xC9CCD0);
        m.box(2.68, 0.15, 0.15, 2.95, 0.85, 0.85, 0xC9CCD0);
        int glass = v.burned() ? 0x4A4640 : PartModel.mix(0xBFD6E2, 0xFF8030, Math.max(0, (v.temperatureC() - 150) / 300));
        m.box(1.32, 0.2, 0.2, 2.68, 0.8, 0.8, glass);
        return m;
    }
}

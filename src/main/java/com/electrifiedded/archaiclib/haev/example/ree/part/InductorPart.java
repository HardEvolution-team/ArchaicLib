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
 * Ferrite-core inductor: E6 values 1 µH – 10 H with a rated (saturation) current. Carries a real DC
 * winding resistance; its current is continuous across ticks (cut the circuit and it fights back).
 * Driven past its saturation current the ferrite saturates and the inductance collapses; sustained
 * overcurrent cooks the enamel.
 */
public final class InductorPart extends PartDefinition {

    static final double[] RATING_A = {0.1, 0.3, 1, 3, 10};
    private static final int CORE = 0x3B3B3E;
    private static final int COPPER = 0xB8733A;

    InductorPart() { super("inductor", "Inductor"); }

    @Override public List<Pin> pins() { return List.of(new Pin("a", 0, 0, 0), new Pin("b", 3, 0, 0)); }

    @Override public List<int[]> bodyCells() { return List.of(new int[]{1, 0, 0}, new int[]{2, 0, 0}); }

    @Override
    public List<PartParam> params() {
        return List.of(
                PartParam.series("l", "Inductance", "H", PartParam.E6, 1e-6, 10, 10e-3),
                PartParam.choice("i", "Rated current", 2, "100 mA", "300 mA", "1 A", "3 A", "10 A"));
    }

    @Override public int stateSize() { return 2; } // [0] = coil current, [1] = last peak current

    private static double rated(PartInstance p) { return RATING_A[(int) p.param(1)]; }

    static double dcr(double henries, double ratedA) {
        return Math.max(0.005, Math.min(1000, 0.3 * Math.sqrt(henries / 1e-3) / Math.sqrt(ratedA)));
    }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        if (p.burned()) return;
        double l = p.param(0);
        double isat = 1.2 * rated(p);
        if (p.state(1) > isat) l *= isat / p.state(1); // saturated core
        int mid = c.newInternalNode();
        p.setComp(0, c.addComponent(new Component.Resistor(ReeParts.node(n, "a"), mid, dcr(p.param(0), rated(p)))));
        p.setComp(1, c.addComponent(new Component.Inductor(mid, ReeParts.node(n, "b"), l, p.state(0))));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int a = ReeParts.node(n, "a"), b = ReeParts.node(n, "b");
        if (p.comp(1) < 0) { p.setReadout(s.voltageAcross(a, b), 0, 0); return; }
        double i = s.componentFinalState(p.comp(1));
        p.setState(0, i);
        p.setState(1, s.componentCurrentPeak(p.comp(1)));
        p.setReadout(s.voltageAcross(a, b), s.componentCurrentRms(p.comp(0)), s.componentPower(p.comp(0)));
        p.setExtra(0, i);
        p.setExtra(1, 0.5 * p.param(0) * i * i);
    }

    // Rated current → ~60 °C rise; enamel fails ~180 °C.
    @Override public double thermalResistance(PartInstance p) {
        double r = rated(p);
        return 40.0 / (r * r * dcr(p.param(0), r));
    }
    @Override public double thermalCapacity(PartInstance p) { return 20.0 / thermalResistance(p); }
    @Override public double failTemperature(PartInstance p) { return 180; }
    @Override public String failureDescription(PartInstance p) { return "winding burned open"; }

    @Override public String[] extraLabels() { return new String[]{"Coil current", "Energy"}; }
    @Override public String[] extraUnits() { return new String[]{"A", "J"}; }

    @Override
    public PartModel model(PartVisual v) {
        PartModel m = new PartModel();
        m.lead(0, 1.1, ReeParts.LEAD).lead(3, 2.9, ReeParts.LEAD);
        m.box(1.1, 0.3, 0.3, 2.9, 0.7, 0.7, PartModel.heatTint(CORE, v.temperatureC(), v.burned()));
        int cu = PartModel.heatTint(COPPER, v.temperatureC(), v.burned());
        for (int k = 0; k < 4; k++) {
            double x = 1.2 + k * 0.42;
            m.box(x, 0.12, 0.12, x + 0.26, 0.88, 0.88, cu);
        }
        return m;
    }
}

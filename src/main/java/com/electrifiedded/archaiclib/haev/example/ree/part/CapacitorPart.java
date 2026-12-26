package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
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
 * Aluminium electrolytic capacitor: E6 values 1 pF – 100 mF, voltage ratings 6.3 – 450 V, a real ESR.
 * It HOLDS its charge — disconnect a charged cap and it stays charged; bridge its pins and it dumps
 * that energy. It is polarized: more than ~1.5 V reversed, or 30 % over its rating, and it vents.
 */
public final class CapacitorPart extends PartDefinition {

    static final double[] RATING_V = {6.3, 16, 25, 50, 100, 250, 450};
    private static final int CAN = 0x1F3A7A;
    private static final int STRIPE = 0xC9D2E0;
    private static final int TOP = 0xB9BDC2;

    CapacitorPart() { super("capacitor", "Electrolytic Capacitor"); }

    @Override public List<Pin> pins() {
        return List.of(new Pin("+", 0, 0, 0, Polarity.POSITIVE), new Pin("-", 2, 0, 0, Polarity.NEGATIVE));
    }

    @Override public List<int[]> bodyCells() {
        return List.of(new int[]{1, 0, 0}, new int[]{1, 0, 1}, new int[]{1, 0, 2});
    }

    @Override
    public List<PartParam> params() {
        return List.of(
                PartParam.series("c", "Capacitance", "F", PartParam.E6, 1e-12, 0.1, 100e-6),
                PartParam.choice("v", "Voltage rating", 3, "6.3 V", "16 V", "25 V", "50 V", "100 V", "250 V", "450 V"));
    }

    @Override public int stateSize() { return 1; } // [0] = voltage on the dielectric

    static double esr(double farads) {
        return Math.max(0.005, Math.min(20, 0.5 / Math.sqrt(farads * 1e6)));
    }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        if (p.burned()) return; // vented: open
        int plus = ReeParts.node(n, "+"), minus = ReeParts.node(n, "-");
        int mid = c.newInternalNode();
        p.setComp(0, c.addComponent(new Component.Resistor(plus, mid, esr(p.param(0)))));
        p.setComp(1, c.addComponent(new Component.Capacitor(mid, minus, p.param(0), p.state(0))));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int plus = ReeParts.node(n, "+"), minus = ReeParts.node(n, "-");
        if (p.comp(1) < 0) { p.setReadout(s.voltageAcross(plus, minus), 0, 0); return; }
        double vc = s.componentFinalState(p.comp(1));
        p.setState(0, vc);
        p.setReadout(s.voltageAcross(plus, minus), s.componentCurrentRms(p.comp(0)), s.componentPower(p.comp(0)));
        p.setExtra(0, vc);
        p.setExtra(1, 0.5 * p.param(0) * vc * vc);

        double rated = RATING_V[(int) p.param(1)];
        double peak = s.componentVoltagePeak(p.comp(1));
        double mean = s.componentVoltageMean(p.comp(1));
        if (peak > rated * 1.3 || mean < -1.5 || vc < -1.5) {
            p.setState(0, 0);
            p.requestFailure();
        }
    }

    @Override public double thermalResistance(PartInstance p) { return 60; }
    @Override public double thermalCapacity(PartInstance p) { return 0.3 + 5000 * p.param(0); }
    @Override public double failTemperature(PartInstance p) { return 125; } // electrolyte boils
    @Override public String failureDescription(PartInstance p) { return "vented"; }

    @Override public String[] extraLabels() { return new String[]{"Charge", "Energy"}; }
    @Override public String[] extraUnits() { return new String[]{"V", "J"}; }

    @Override
    public PartModel model(PartVisual v) {
        PartModel m = new PartModel();
        m.lead(0, 1.05, ReeParts.LEAD).lead(2, 1.95, ReeParts.LEAD);
        int can = PartModel.heatTint(CAN, v.temperatureC(), v.burned());
        m.box(1.05, 0.05, 0.05, 1.95, 0.95, 2.3, can);
        m.box(1.82, 0.25, 0.3, 1.97, 0.75, 2.2, v.burned() ? 0x3A3A3A : STRIPE); // − stripe
        if (v.burned()) {
            m.box(1.15, 0.15, 2.3, 1.85, 0.85, 2.55, 0x5A4632); // bulged, leaking top
        } else {
            m.box(1.12, 0.12, 2.3, 1.88, 0.88, 2.36, TOP);
        }
        return m;
    }
}

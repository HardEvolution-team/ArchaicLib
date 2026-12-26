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
 * P-N junction diode on the Shockley equation with series resistance and reverse breakdown. Models:
 * 1N4007 (1 A rectifier), 1N4148 (fast small-signal), 1N5819 (Schottky, low drop), 1N4733 (5.1 V
 * zener — conducts in reverse at its zener voltage, a regulator). Overheated junctions fail SHORT,
 * like real silicon.
 */
public final class DiodePart extends PartDefinition {

    /** vf @ iRef, emission n, Rs, breakdown (0 = use zener formula), Rth, Cth, body colour. */
    private record Model(double vf, double iRef, double n, double rs, double bv, double rth, double cth,
                         int body, int band) {}

    private static final Model[] MODELS = {
            new Model(0.93, 1.0, 1.8, 0.03, 1000, 60, 0.5, 0x1C1C1C, 0xC9CCD0),   // 1N4007
            new Model(0.75, 0.010, 1.9, 0.8, 100, 350, 0.05, 0xD06A2A, 0x1C1C1C), // 1N4148 glass
            new Model(0.45, 1.0, 1.1, 0.04, 40, 80, 0.5, 0x1C1C1C, 0xC9CCD0),     // 1N5819
            new Model(0.90, 0.1, 1.5, 2.0, -5.1, 120, 0.8, 0xD06A2A, 0x1C1C1C),   // 1N4733 zener
    };

    DiodePart() { super("diode", "Diode"); }

    @Override public List<Pin> pins() { return List.of(new Pin("a", 0, 0, 0), new Pin("k", 3, 0, 0)); }

    @Override public List<int[]> bodyCells() { return List.of(new int[]{1, 0, 0}, new int[]{2, 0, 0}); }

    @Override
    public List<PartParam> params() {
        return List.of(PartParam.choice("m", "Model", 0,
                "1N4007 rectifier", "1N4148 signal", "1N5819 Schottky", "1N4733 zener 5.1 V"));
    }

    private static Model model(PartInstance p) { return MODELS[(int) p.param(0)]; }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        int a = ReeParts.node(n, "a"), k = ReeParts.node(n, "k");
        if (p.burned()) { // junction failed short
            p.setComp(0, c.addComponent(new Component.Resistor(a, k, 0.05)));
            return;
        }
        Model m = model(p);
        double is = Component.ShockleyDiode.saturationFor(m.vf - m.rs * m.iRef, m.iRef, m.n);
        double bv = m.bv;
        if (bv < 0) {
            // Zener: place the knee so the drop is exactly |bv| at its 49 mA test current.
            bv = -bv - m.n * Component.VT * Math.log(0.049 / is);
        }
        int mid = c.newInternalNode();
        p.setComp(0, c.addComponent(new Component.Resistor(a, mid, m.rs)));
        p.setComp(1, c.addComponent(new Component.ShockleyDiode(mid, k, is, m.n, bv)));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int a = ReeParts.node(n, "a"), k = ReeParts.node(n, "k");
        double pw = s.componentPower(p.comp(0)) + (p.comp(1) >= 0 ? s.componentPower(p.comp(1)) : 0);
        p.setReadout(s.voltageAcross(a, k), s.componentCurrentRms(p.comp(0)), pw);
        p.setExtra(0, s.componentCurrentMean(p.comp(0)));
    }

    @Override public double thermalResistance(PartInstance p) { return model(p).rth; }
    @Override public double thermalCapacity(PartInstance p) { return model(p).cth; }
    @Override public double failTemperature(PartInstance p) { return 250; }
    @Override public String failureDescription(PartInstance p) { return "junction shorted"; }

    @Override public String[] extraLabels() { return new String[]{"Mean current"}; }
    @Override public String[] extraUnits() { return new String[]{"A"}; }

    @Override
    public PartModel model(PartVisual v) {
        Model md = MODELS[(int) v.param(0)];
        PartModel m = new PartModel();
        m.lead(0, 1.15, ReeParts.LEAD).lead(3, 2.85, ReeParts.LEAD);
        double h = md == MODELS[1] || md == MODELS[3] ? 0.22 : 0.27;
        m.box(1.15, 0.5 - h, 0.5 - h, 2.85, 0.5 + h, 0.5 + h,
                PartModel.heatTint(md.body, v.temperatureC(), v.burned()));
        m.box(2.45, 0.5 - h - 0.02, 0.5 - h - 0.02, 2.62, 0.5 + h + 0.02, 0.5 + h + 0.02, md.band); // cathode
        return m;
    }
}

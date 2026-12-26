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
 * A 5 mm LED. Each colour has its real knee voltage at the 20 mA nominal current (red 1.9 V … blue /
 * white ~3 V), a 5 V reverse breakdown and ~8 Ω bulk resistance. Brightness follows the forward
 * current; it needs a series resistor — hang one straight on a battery and it dies in seconds.
 */
public final class LedPart extends PartDefinition {

    static final String[] NAMES = {"Red", "Yellow", "Green", "Blue", "White"};
    static final double[] VF = {1.9, 2.0, 2.1, 3.0, 3.1};
    static final double[] N = {2.0, 2.0, 2.2, 2.8, 2.8};
    static final int[] LIT = {0xFF2A1A, 0xFFD21A, 0x33FF3A, 0x2A6BFF, 0xF4F6FF};
    static final double RS = 8.0;
    static final double I_NOM = 0.020;

    LedPart() { super("led", "LED"); }

    @Override public List<Pin> pins() { return List.of(new Pin("a", 0, 0, 0), new Pin("k", 2, 0, 0)); }

    @Override public List<int[]> bodyCells() { return List.of(new int[]{1, 0, 0}, new int[]{1, 0, 1}); }

    @Override
    public List<PartParam> params() {
        return List.of(PartParam.choice("c", "Colour", 0, NAMES));
    }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        if (p.burned()) return; // dead LED is open
        int col = (int) p.param(0);
        double is = Component.ShockleyDiode.saturationFor(VF[col] - RS * I_NOM, I_NOM, N[col]);
        int mid = c.newInternalNode();
        p.setComp(0, c.addComponent(new Component.Resistor(ReeParts.node(n, "a"), mid, RS)));
        p.setComp(1, c.addComponent(new Component.ShockleyDiode(mid, ReeParts.node(n, "k"), is, N[col], 5.0)));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int a = ReeParts.node(n, "a"), k = ReeParts.node(n, "k");
        if (p.comp(1) < 0) { p.setReadout(s.voltageAcross(a, k), 0, 0); p.setGlow(0); return; }
        double iMean = s.componentCurrentMean(p.comp(1));
        double pw = s.componentPower(p.comp(0)) + s.componentPower(p.comp(1));
        p.setReadout(s.voltageAcross(a, k), s.componentCurrentRms(p.comp(0)), pw);
        double brightness = Math.max(0, iMean) / I_NOM;
        p.setGlow(brightness < 0.002 ? 0 : Math.min(1.5, brightness));
        p.setExtra(0, 100 * brightness);
    }

    // ~40 °C rise at the nominal 20 mA; the die dies around 160 °C (≈ 80 mA sustained).
    @Override public double thermalResistance(PartInstance p) { return 800; }
    @Override public double thermalCapacity(PartInstance p) { return 0.0025; }
    @Override public double failTemperature(PartInstance p) { return 160; }
    @Override public String failureDescription(PartInstance p) { return "burned out"; }

    @Override public String[] extraLabels() { return new String[]{"Brightness"}; }
    @Override public String[] extraUnits() { return new String[]{"%"}; }

    @Override
    public PartModel model(PartVisual v) {
        int col = (int) Math.max(0, Math.min(LIT.length - 1, v.param(0)));
        PartModel m = new PartModel();
        m.lead(0, 1.12, ReeParts.LEAD).lead(2, 1.88, ReeParts.LEAD);
        int dim = PartModel.mix(LIT[col], 0x1A1A1A, 0.62);
        int lens = v.burned() ? PartModel.mix(dim, 0x101010, 0.6)
                : PartModel.mix(dim, LIT[col], Math.min(1, Math.sqrt(v.glow())));
        m.box(1.05, 0.05, 0.02, 1.95, 0.95, 0.32, PartModel.mix(dim, 0x000000, 0.2)); // rim
        if (v.glow() > 0.02 && !v.burned()) {
            m.glow(1.12, 0.12, 0.32, 1.88, 0.88, 1.32, lens);
            m.glow(1.25, 0.25, 1.32, 1.75, 0.75, 1.55, lens);
        } else {
            m.box(1.12, 0.12, 0.32, 1.88, 0.88, 1.32, lens);
            m.box(1.25, 0.25, 1.32, 1.75, 0.75, 1.55, lens);
        }
        return m;
    }
}

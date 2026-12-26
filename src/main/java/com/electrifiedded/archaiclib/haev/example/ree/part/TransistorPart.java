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
 * Bipolar transistor in a TO-92 package, Ebers–Moll model: cut-off, active and saturation regions,
 * so it works both as an amplifier and as a switch. Pinout E–B–C left to right. Over-dissipation
 * fails the die collector-emitter SHORT (the usual way transistors die).
 */
public final class TransistorPart extends PartDefinition {

    /** Is, βF, βR, base spreading resistance, Rth (no heatsink), Cth. */
    private record Model(String name, double is, double betaF, double betaR, double rb, double rth, double cth) {}

    private static final Model[] NPN_MODELS = {
            new Model("2N2222 general", 1e-14, 200, 6, 10, 200, 0.06),
            new Model("BC547 small signal", 7e-15, 300, 8, 15, 250, 0.05),
            new Model("TIP31C power", 1e-12, 50, 3, 3, 62, 1.5),
    };
    private static final Model[] PNP_MODELS = {
            new Model("2N2907 general", 1e-14, 200, 6, 10, 200, 0.06),
            new Model("BC557 small signal", 7e-15, 300, 8, 15, 250, 0.05),
            new Model("TIP32C power", 1e-12, 50, 3, 3, 62, 1.5),
    };

    private final boolean pnp;

    TransistorPart(boolean pnp) {
        super(pnp ? "transistor_pnp" : "transistor_npn", pnp ? "PNP Transistor" : "NPN Transistor");
        this.pnp = pnp;
    }

    private Model[] models() { return pnp ? PNP_MODELS : NPN_MODELS; }

    private Model model(PartInstance p) { return models()[(int) p.param(0)]; }

    @Override
    public List<Pin> pins() {
        return List.of(new Pin("e", 0, 0, 0), new Pin("b", 2, 0, 0), new Pin("c", 4, 0, 0));
    }

    @Override
    public List<int[]> bodyCells() {
        return List.of(new int[]{1, 0, 0}, new int[]{3, 0, 0},
                new int[]{0, 0, 1}, new int[]{1, 0, 1}, new int[]{2, 0, 1}, new int[]{3, 0, 1}, new int[]{4, 0, 1});
    }

    @Override
    public List<PartParam> params() {
        Model[] ms = models();
        String[] names = new String[ms.length];
        for (int i = 0; i < ms.length; i++) names[i] = ms[i].name;
        return List.of(PartParam.choice("m", "Model", 0, names));
    }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        int e = ReeParts.node(n, "e"), b = ReeParts.node(n, "b"), col = ReeParts.node(n, "c");
        if (p.burned()) {
            p.setComp(2, c.addComponent(new Component.Resistor(col, e, 0.5)));
            return;
        }
        Model m = model(p);
        int bi = c.newInternalNode();
        p.setComp(0, c.addComponent(new Component.Resistor(b, bi, m.rb)));
        p.setComp(1, c.addComponent(new Component.Bjt(col, bi, e, pnp, m.is, m.betaF, m.betaR)));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int e = ReeParts.node(n, "e"), col = ReeParts.node(n, "c");
        if (p.comp(1) < 0) {
            double i = p.comp(2) >= 0 ? s.componentCurrentRms(p.comp(2)) : 0;
            p.setReadout(s.voltageAcross(col, e), i, 0);
            return;
        }
        double ic = s.componentCurrentRms(p.comp(1));
        double ib = s.componentCurrentRms(p.comp(0));
        p.setReadout(s.voltageAcross(col, e), ic, s.componentPower(p.comp(0)) + s.componentPower(p.comp(1)));
        p.setExtra(0, ib);
        p.setExtra(1, ib > 1e-9 ? ic / ib : 0);
    }

    @Override public double thermalResistance(PartInstance p) { return model(p).rth; }
    @Override public double thermalCapacity(PartInstance p) { return model(p).cth; }
    @Override public double failTemperature(PartInstance p) { return 250; }
    @Override public String failureDescription(PartInstance p) { return "collector-emitter shorted"; }

    @Override public String[] extraLabels() { return new String[]{"Base current", "Current gain"}; }
    @Override public String[] extraUnits() { return new String[]{"A", ""}; }

    @Override
    public PartModel model(PartVisual v) {
        boolean power = (int) v.param(0) == 2;
        PartModel m = new PartModel();
        for (int x : new int[]{0, 2, 4}) m.riser(x, 1.1, ReeParts.LEAD);
        int body = PartModel.heatTint(0x1A1A1C, v.temperatureC(), v.burned());
        if (power) {
            m.box(0.1, 0.05, 1.1, 4.9, 0.95, 1.8, body);
            m.box(0.1, 0.35, 1.8, 4.9, 0.95, 1.95, 0xB9BDC2); // metal tab
        } else {
            m.box(0.15, 0.1, 1.1, 4.85, 0.9, 1.95, body);
            m.box(0.35, 0.9, 1.25, 4.65, 0.93, 1.8, pnp ? 0x4A6FA5 : 0x6A6A6A); // flat face marking
        }
        return m;
    }
}

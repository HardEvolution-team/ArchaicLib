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
 * Carbon-film resistor. E12 values 0.1 Ω – 10 MΩ, power rating 1/8 – 5 W. The body wears the real
 * IEC 60062 colour code for its value. At its rated power the body runs ~150 °C (as real ones do);
 * at roughly 2.5× rating it chars and goes open.
 */
public final class ResistorPart extends PartDefinition {

    static final double[] RATING_W = {0.125, 0.25, 0.5, 1, 2, 5};
    private static final int BODY = 0xCDB58A;

    /** IEC 60062 band colours for digits 0–9. */
    static final int[] BAND = {0x111111, 0x6B3A1E, 0xC62828, 0xEF6C00, 0xF4D21F,
            0x2E7D32, 0x1E4FC2, 0x7B2C9E, 0x7A7A7A, 0xF2F2F2};
    static final int GOLD = 0xC9A227;
    static final int SILVER = 0xB8B8B8;

    ResistorPart() { super("resistor", "Resistor"); }

    @Override public List<Pin> pins() { return List.of(new Pin("a", 0, 0, 0), new Pin("b", 3, 0, 0)); }

    @Override public List<int[]> bodyCells() { return List.of(new int[]{1, 0, 0}, new int[]{2, 0, 0}); }

    @Override
    public List<PartParam> params() {
        return List.of(
                PartParam.series("r", "Resistance", "Ω", PartParam.E12, 0.1, 10e6, 1000),
                PartParam.choice("p", "Rating", 1, "1/8 W", "1/4 W", "1/2 W", "1 W", "2 W", "5 W"));
    }

    private static double rating(PartInstance p) { return RATING_W[(int) p.param(1)]; }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        if (p.burned()) return; // charred open
        p.setComp(0, c.addComponent(new Component.Resistor(ReeParts.node(n, "a"), ReeParts.node(n, "b"), p.param(0))));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        if (p.comp(0) < 0) { p.setReadout(s.voltageAcross(ReeParts.node(n, "a"), ReeParts.node(n, "b")), 0, 0); return; }
        p.setReadout(s.componentVoltageRms(p.comp(0)), s.componentCurrentRms(p.comp(0)), s.componentPower(p.comp(0)));
    }

    // Rated power puts the body at ~150 °C; film chars/opens at 350 °C.
    @Override public double thermalResistance(PartInstance p) { return 130.0 / rating(p); }
    @Override public double thermalCapacity(PartInstance p) {
        double tau = 6.0 * Math.sqrt(rating(p) / 0.25);
        return tau / thermalResistance(p);
    }
    @Override public double failTemperature(PartInstance p) { return 350; }
    @Override public String failureDescription(PartInstance p) { return "charred open"; }

    @Override
    public PartModel model(PartVisual v) {
        PartModel m = new PartModel();
        m.lead(0, 1.1, ReeParts.LEAD).lead(3, 2.9, ReeParts.LEAD);
        int body = PartModel.heatTint(BODY, v.temperatureC(), v.burned());
        double w = 1 + Math.min(1, Math.log10(Math.max(1, RATING_W[(int) v.param(1)] / 0.25)) * 0.25);
        double h0 = 0.5 - 0.3 * w, h1 = 0.5 + 0.3 * w;
        m.box(1.1, h0, h0, 2.9, h1, h1, body);
        if (!v.burned()) {
            int[] bands = bands(v.param(0));
            double[] xs = {1.3, 1.6, 1.9, 2.55};
            for (int i = 0; i < 4; i++) {
                m.box(xs[i], h0 - 0.02, h0 - 0.02, xs[i] + 0.16, h1 + 0.02, h1 + 0.02, bands[i]);
            }
        }
        return m;
    }

    /** Colour bands: digit, digit, multiplier, tolerance (5 % gold). */
    static int[] bands(double ohms) {
        int exp = (int) Math.floor(Math.log10(ohms) + 1e-9) - 1;
        int digits = (int) Math.round(ohms / Math.pow(10, exp));
        if (digits >= 100) { digits /= 10; exp++; }
        int d1 = Math.max(0, Math.min(9, digits / 10)), d2 = Math.max(0, Math.min(9, digits % 10));
        int mult = exp >= 0 && exp <= 9 ? BAND[exp] : exp == -1 ? GOLD : SILVER;
        return new int[]{BAND[d1], BAND[d2], mult, GOLD};
    }
}

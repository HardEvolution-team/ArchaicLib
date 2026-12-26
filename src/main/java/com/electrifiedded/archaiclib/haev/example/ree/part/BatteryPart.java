package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Waveform;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartModel;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartParam;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual;

import java.util.List;
import java.util.Map;

/**
 * An electrochemical cell: open-circuit voltage that follows its state of charge along a realistic
 * discharge curve, a real internal resistance, and a finite capacity in amp-hours that actually runs
 * down in real time. Rechargeable chemistries charge when current is pushed in; overcharging (or
 * charging an alkaline) turns the energy into heat. Short a Li-ion cell and its ~100 A through the
 * internal resistance drives it into thermal runaway.
 */
public final class BatteryPart extends PartDefinition {

    /** Full/empty open-circuit voltage, capacity, internal R, rechargeable, Rth, Cth, fail °C, colours. */
    private record Chem(String name, double vFull, double vEmpty, double ah, double rInt, boolean recharge,
                        double rth, double cth, double failC, String failText, int wrap, int cap) {}

    private static final Chem[] CHEMS = {
            new Chem("Alkaline AA 1.5 V", 1.60, 0.90, 2.5, 0.15, false, 25, 23, 85, "leaked",
                    0x202020, 0xB8733A),
            new Chem("NiMH AA 1.2 V", 1.42, 1.00, 2.0, 0.03, true, 25, 26, 95, "vented",
                    0x2E6B35, 0xC9CCD0),
            new Chem("Li-ion 18650 3.7 V", 4.20, 3.00, 3.0, 0.04, true, 15, 45, 130,
                    "thermal runaway", 0x1E4FA3, 0xC9CCD0),
            new Chem("Lead-acid 12 V 7 Ah", 12.9, 11.6, 7.0, 0.02, true, 3, 1500, 70, "boiled dry",
                    0x3A3A3A, 0xC62828),
    };

    BatteryPart() { super("battery", "Battery Cell"); }

    @Override public List<Pin> pins() {
        return List.of(new Pin("-", 0, 0, 0, Polarity.NEGATIVE), new Pin("+", 5, 0, 0, Polarity.POSITIVE));
    }

    @Override public List<int[]> bodyCells() {
        return List.of(new int[]{1, 0, 0}, new int[]{2, 0, 0}, new int[]{3, 0, 0}, new int[]{4, 0, 0},
                new int[]{1, 0, 1}, new int[]{2, 0, 1}, new int[]{3, 0, 1}, new int[]{4, 0, 1});
    }

    @Override
    public List<PartParam> params() {
        String[] names = new String[CHEMS.length];
        for (int i = 0; i < CHEMS.length; i++) names[i] = CHEMS[i].name;
        return List.of(PartParam.choice("chem", "Chemistry", 2, names));
    }

    @Override public int stateSize() { return 2; } // [0] = state of charge 0..1, [1] = extra heat W

    @Override public void initState(PartInstance p) { p.setState(0, 1.0); }

    private static Chem chem(PartInstance p) { return CHEMS[(int) p.param(0)]; }

    /** Open-circuit voltage vs state of charge: steep knee near empty, sloped plateau above. */
    static double emf(double vFull, double vEmpty, double soc) {
        soc = Math.max(0, Math.min(1, soc));
        double curve = 0.12 * (1 - Math.exp(-30 * soc)) + 0.88 * Math.pow(soc, 1.3);
        return vEmpty + (vFull - vEmpty) * curve;
    }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        if (p.burned()) return; // a dead cell is open
        Chem ch = chem(p);
        int minus = ReeParts.node(n, "-"), plus = ReeParts.node(n, "+");
        int mid = c.newInternalNode();
        p.setComp(0, c.addComponent(new Component.VoltageSource(mid, minus,
                Waveform.dc(emf(ch.vFull, ch.vEmpty, p.state(0))))));
        p.setComp(1, c.addComponent(new Component.Resistor(mid, plus, ch.rInt)));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int minus = ReeParts.node(n, "-"), plus = ReeParts.node(n, "+");
        Chem ch = chem(p);
        if (p.comp(0) < 0) { p.setReadout(0, 0, 0); return; }
        // Discharge current flows OUT of + : against the source's pos→neg branch direction.
        double discharge = -s.componentCurrentMean(p.comp(0));
        double emf = emf(ch.vFull, ch.vEmpty, p.state(0));
        double soc = p.state(0);
        double heat = s.componentPower(p.comp(1)); // I²·Rint
        if (discharge >= 0) {
            soc -= discharge * seconds / (3600 * ch.ah);
        } else {
            double charge = -discharge;
            if (!ch.recharge) {
                heat += charge * emf; // electrolysis: all of it becomes heat (and gas)
            } else if (soc >= 1.0) {
                heat += charge * emf; // overcharge
            } else {
                soc += 0.95 * charge * seconds / (3600 * ch.ah);
                heat += 0.05 * charge * emf;
            }
        }
        p.setState(0, Math.max(0, Math.min(1, soc)));
        p.setReadout(s.voltageAcross(plus, minus), s.componentCurrentRms(p.comp(1)), heat);
        p.setExtra(0, 100 * p.state(0));
        p.setExtra(1, emf);
    }

    @Override public double thermalResistance(PartInstance p) { return chem(p).rth; }
    @Override public double thermalCapacity(PartInstance p) { return chem(p).cth; }
    @Override public double failTemperature(PartInstance p) { return chem(p).failC; }
    @Override public String failureDescription(PartInstance p) { return chem(p).failText; }

    @Override public String[] extraLabels() { return new String[]{"State of charge", "Open-circuit V"}; }
    @Override public String[] extraUnits() { return new String[]{"%", "V"}; }

    @Override
    public PartModel model(PartVisual v) {
        Chem ch = CHEMS[(int) Math.max(0, Math.min(CHEMS.length - 1, v.param(0)))];
        PartModel m = new PartModel();
        m.lead(0, 1.05, ReeParts.LEAD).lead(5, 4.95, ReeParts.LEAD);
        int wrap = PartModel.heatTint(ch.wrap, v.temperatureC(), v.burned());
        m.box(1.05, 0.04, 0.04, 4.95, 0.96, 1.9, wrap);
        m.box(4.2, 0.02, 0.02, 4.95, 0.98, 1.92, PartModel.heatTint(ch.cap, v.temperatureC(), v.burned()));
        m.box(4.95, 0.3, 0.6, 5.12, 0.7, 1.3, 0xC9CCD0);  // + nub
        m.box(0.9, 0.12, 0.2, 1.05, 0.88, 1.75, 0x9A9EA3); // − disc
        if (v.burned()) m.box(1.4, 0.2, 1.9, 3.6, 0.8, 2.0, 0x6B5A2A); // leaked crust
        return m;
    }
}

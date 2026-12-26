package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Circuit;
import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartModel;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual;

import java.util.List;
import java.util.Map;

/**
 * SPST toggle switch: 20 mΩ closed, open air gap otherwise. Right-click flips it. Rated ~5 A; the
 * contact resistance heats with I², so a dead short through it eventually welds/burns the contacts.
 */
public final class SwitchPart extends PartDefinition {

    private static final double R_CLOSED = 0.02;

    SwitchPart() { super("switch", "Toggle Switch"); }

    @Override public List<Pin> pins() { return List.of(new Pin("a", 0, 0, 0), new Pin("b", 2, 0, 0)); }

    @Override public List<int[]> bodyCells() { return List.of(new int[]{1, 0, 0}, new int[]{1, 0, 1}); }

    @Override public boolean toggleOnUse() { return true; }

    @Override
    public void stamp(PartInstance p, Circuit c, Map<String, Integer> n) {
        if (p.burned() || !p.toggled()) return;
        p.setComp(0, c.addComponent(new Component.Resistor(ReeParts.node(n, "a"), ReeParts.node(n, "b"), R_CLOSED)));
    }

    @Override
    public void onSolved(PartInstance p, Circuit.Solution s, Map<String, Integer> n, double seconds) {
        int a = ReeParts.node(n, "a"), b = ReeParts.node(n, "b");
        if (p.comp(0) < 0) { p.setReadout(s.voltageAcross(a, b), 0, 0); return; }
        p.setReadout(s.voltageAcross(a, b), s.componentCurrentRms(p.comp(0)), s.componentPower(p.comp(0)));
    }

    // 5 A → 0.5 W → ~45 °C rise; contacts fail ~220 °C (~10 A sustained).
    @Override public double thermalResistance(PartInstance p) { return 50; }
    @Override public double thermalCapacity(PartInstance p) { return 0.4; }
    @Override public double failTemperature(PartInstance p) { return 220; }
    @Override public String failureDescription(PartInstance p) { return "contacts burned"; }

    @Override
    public PartModel model(PartVisual v) {
        PartModel m = new PartModel();
        m.lead(0, 1.05, ReeParts.LEAD).lead(2, 1.95, ReeParts.LEAD);
        m.box(1.05, 0.1, 0.02, 1.95, 0.9, 0.62, PartModel.heatTint(0x2B2B2E, v.temperatureC(), v.burned()));
        m.box(1.35, 0.35, 0.62, 1.65, 0.65, 0.7, 0x9A9EA3); // bushing
        boolean closed = v.toggled();
        double x0 = closed ? 1.52 : 1.18;
        m.box(x0, 0.42, 0.7, x0 + 0.3, 0.58, 1.55, 0xC9CCD0); // lever
        m.box(x0 - 0.02, 0.4, 1.55, x0 + 0.32, 0.6, 1.72, closed ? 0x2E9E3A : 0xB02A2A);
        return m;
    }
}

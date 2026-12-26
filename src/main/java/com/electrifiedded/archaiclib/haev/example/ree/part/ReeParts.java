package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry;

import java.util.List;

/**
 * The example part catalogue. Every number is a real datasheet-order value: resistors in the E12
 * series with power ratings, electrolytics with ESR and voltage ratings, 1N400x/1N4148/1N5819/zener
 * diodes, coloured LEDs with their true knee voltages, 2N2222/BC547/TIP31-class transistors, real
 * battery chemistries, and fuses. Parts die the way real ones do — by heat, overvoltage or reverse
 * polarity.
 */
public final class ReeParts {

    public static final int LEAD = 0xB9BDC2;   // tinned copper lead

    public static final ResistorPart RESISTOR = PartRegistry.register(new ResistorPart());
    public static final CapacitorPart CAPACITOR = PartRegistry.register(new CapacitorPart());
    public static final InductorPart INDUCTOR = PartRegistry.register(new InductorPart());
    public static final DiodePart DIODE = PartRegistry.register(new DiodePart());
    public static final LedPart LED = PartRegistry.register(new LedPart());
    public static final SwitchPart SWITCH = PartRegistry.register(new SwitchPart());
    public static final TransistorPart NPN = PartRegistry.register(new TransistorPart(false));
    public static final TransistorPart PNP = PartRegistry.register(new TransistorPart(true));
    public static final BatteryPart BATTERY = PartRegistry.register(new BatteryPart());
    public static final FusePart FUSE = PartRegistry.register(new FusePart());

    private ReeParts() {}

    /** Force class init (registration) at a known time. */
    public static List<PartDefinition> all() {
        return List.of(RESISTOR, CAPACITOR, INDUCTOR, DIODE, LED, SWITCH, NPN, PNP, BATTERY, FUSE);
    }

    static int node(java.util.Map<String, Integer> nodes, String pin) {
        Integer n = nodes.get(pin);
        return n == null ? 0 : n;
    }
}

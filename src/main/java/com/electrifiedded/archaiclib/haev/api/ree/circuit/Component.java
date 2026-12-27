package com.electrifiedded.archaiclib.haev.api.ree.circuit;

import com.electrifiedded.archaiclib.haev.api.ree.Complex;

/**
 * A circuit element for the {@link Circuit} solver. Nodes are non-negative integers; node {@code 0}
 * is ground (the voltage reference). Each element knows how to "stamp" itself into the Modified Nodal
 * Analysis system; the time-domain solver additionally uses each element's companion model.
 *
 * <p>Linear elements ({@link Resistor}, {@link Inductor}, {@link Capacitor}, {@link CurrentSource})
 * contribute admittance/current stamps only. A {@link VoltageSource} and a {@link WindingBranch} add
 * one branch-current unknown each. {@link Diode} / {@link TransistorNpn} are the legacy
 * piecewise-linear semiconductors; {@link ShockleyDiode} / {@link Bjt} are the physical
 * (exponential) ones, solved by Newton–Raphson.
 *
 * <p><b>State.</b> {@link Capacitor#initialVolts}, {@link Inductor#initialAmps} and
 * {@link WindingBranch#initialAmps} are the energy-storage initial conditions for the transient
 * solver; the owner reads the end-of-window value back from
 * {@link Circuit.Solution#componentFinalState} and hands it in again next solve, so charge and flux
 * persist across ticks exactly like the real thing.
 */
public sealed interface Component
        permits Component.Resistor, Component.Inductor, Component.Capacitor,
                 Component.VoltageSource, Component.CurrentSource, Component.Diode,
                 Component.TransistorNpn, Component.WindingBranch,
                 Component.ShockleyDiode, Component.Bjt, Component.SparkGap {

    /** Thermal voltage kT/q at room temperature, volts. */
    double VT = 0.025852;

    /** Number of extra branch-current unknowns this element introduces (voltage sources need one). */
    default int voltageSourceCount() { return 0; }

    /** An ideal resistor of {@code ohms} between two nodes. */
    record Resistor(int a, int b, double ohms) implements Component {
        public Complex admittance(double omega) {
            return Complex.real(ohms == 0 ? 1e12 : 1.0 / ohms);
        }
    }

    /**
     * An ideal inductor. Impedance {@code jωL}; at DC ({@code omega == 0}) it is a short, modelled
     * as a tiny resistance so the linear system stays non-singular.
     */
    record Inductor(int a, int b, double henries, double initialAmps) implements Component {
        public Inductor(int a, int b, double henries) { this(a, b, henries, 0); }

        public Complex admittance(double omega) {
            if (omega == 0) return Complex.real(1e9);         // DC short (large admittance)
            return Complex.J.multiply(omega * henries).reciprocal(); // 1/(jωL)
        }
    }

    /**
     * An ideal capacitor. Admittance {@code jωC}; at DC it is an open circuit (zero admittance),
     * plus a negligible leakage so a purely-capacitive node is still referenced.
     */
    record Capacitor(int a, int b, double farads, double initialVolts) implements Component {
        public Capacitor(int a, int b, double farads) { this(a, b, farads, 0); }

        public Complex admittance(double omega) {
            if (omega == 0) return Complex.real(1e-12);       // DC open (tiny leakage)
            return Complex.J.multiply(omega * farads);        // jωC
        }
    }

    /**
     * An ideal voltage source: {@code volts} = V(pos) - V(neg). Adds a branch-current unknown. The
     * optional {@code waveform} is its time function for the transient solver; without one, the
     * transient solver drives the phasor as a sine at the solve's legacy frequency (or as DC).
     */
    record VoltageSource(int pos, int neg, Complex volts, Waveform waveform) implements Component {
        public VoltageSource(int pos, int neg, Complex volts) { this(pos, neg, volts, null); }

        public VoltageSource(int pos, int neg, Waveform waveform) {
            this(pos, neg, waveform.steadyStateValue(), waveform);
        }

        @Override public int voltageSourceCount() { return 1; }
    }

    /** An ideal current source pushing {@code amps} from node {@code from} to node {@code to}. */
    record CurrentSource(int from, int to, Complex amps) implements Component {}

    /**
     * A diode from {@code anode} to {@code cathode}. Conducts when forward-biased beyond
     * {@code forwardDrop} volts, with on-resistance {@code onResistance}; otherwise blocks with a
     * huge {@code offResistance}. Resolved iteratively (piecewise-linear) by the DC solver.
     */
    record Diode(int anode, int cathode, double forwardDrop, double onResistance, double offResistance)
            implements Component {
        /** A silicon-like default: 0.7 V drop, 0.01 Ω on, 1 MΩ off. */
        public static Diode silicon(int anode, int cathode) {
            return new Diode(anode, cathode, 0.7, 0.01, 1_000_000.0);
        }
    }

    /** Piecewise-linear NPN: base-emitter junction plus beta-controlled collector current. */
    record TransistorNpn(int collector, int base, int emitter, double beta,
                         double forwardDrop, double baseResistance, double offResistance)
            implements Component {}

    /**
     * A winding branch: a coil in series between nodes {@code a} and {@code b}, presented as a single
     * lumped element with copper resistance {@code ohms} <em>and</em> self-inductance {@code henries},
     * plus mutual coupling to other windings on the same core. Adds one branch-current unknown (like a
     * voltage source) so the MNA enforces {@code V_a - V_b = (R + jωL)·I + Σ jωM·I_k} (phasor) or
     * {@code V_a - V_b = R·I + L·dI/dt + Σ M·dI_k/dt} (transient). {@code coreId} groups windings for
     * mutual coupling; it is not a circuit-node index.
     */
    record WindingBranch(int a, int b, double ohms, double henries, int coreId, double initialAmps,
                         double coupling) implements Component {
        public WindingBranch(int a, int b, double ohms, double henries, int coreId) {
            this(a, b, ohms, henries, coreId, 0, Double.NaN);
        }

        public WindingBranch(int a, int b, double ohms, double henries, int coreId, double initialAmps) {
            this(a, b, ohms, henries, coreId, initialAmps, Double.NaN);
        }

        /** Coupling coefficient k of this winding to its core (NaN = the iron-core default). */
        public double k() {
            double k = Double.isNaN(coupling)
                    ? com.electrifiedded.archaiclib.haev.api.ree.magnetics.IronMaterial.CORE_COUPLING : coupling;
            return Math.max(0, Math.min(0.999999, k)); // k = 1 exactly makes the L-matrix singular
        }

        /** Mutual inductance to another winding on the same core: M = sqrt(k1 k2) sqrt(L1 L2). */
        public double mutual(WindingBranch o) {
            return Math.sqrt(k() * o.k()) * Math.sqrt(Math.max(0, henries * o.henries()));
        }

        @Override public int voltageSourceCount() { return 1; }
    }

    /**
     * A physical p-n junction diode (Shockley equation) from {@code anode} to {@code cathode}:
     * {@code I = Is·(e^(V/(n·Vt)) − 1)}, plus reverse avalanche breakdown at {@code breakdownVolts}
     * ({@code Double.POSITIVE_INFINITY} = none). Series resistance, if any, is a separate resistor.
     */
    record ShockleyDiode(int anode, int cathode, double saturationCurrent, double emission,
                         double breakdownVolts) implements Component {

        /** Saturation current that puts the drop at exactly {@code vf} while carrying {@code amps}. */
        public static double saturationFor(double vf, double amps, double emission) {
            return amps / (Math.exp(vf / (emission * VT)) - 1);
        }

        /** Diode current at junction voltage {@code v} (forward conduction + breakdown). */
        public double current(double v) {
            double nvt = emission * VT;
            double i = saturationCurrent * (safeExp(v / nvt) - 1);
            if (Double.isFinite(breakdownVolts)) {
                i -= saturationCurrent * safeExp(-(v + breakdownVolts) / nvt);
            }
            return i;
        }

        /** dI/dV at {@code v}. */
        public double conductance(double v) {
            double nvt = emission * VT;
            double g = saturationCurrent * safeExp(v / nvt) / nvt;
            if (Double.isFinite(breakdownVolts)) {
                g += saturationCurrent * safeExp(-(v + breakdownVolts) / nvt) / nvt;
            }
            return g;
        }
    }

    /**
     * A bipolar junction transistor, Ebers–Moll transport model. {@code pnp} flips every junction
     * polarity. {@code betaF}/{@code betaR} are forward/reverse current gains; the model covers
     * cut-off, forward-active and saturation — a real switch/amplifier, not a gain block.
     */
    record Bjt(int collector, int base, int emitter, boolean pnp,
               double saturationCurrent, double betaF, double betaR) implements Component {}

    /**
     * A gas discharge gap between {@code a} and {@code b} — a spark gap, an arc channel, a Jacob's
     * ladder. Simulated step by step as a hysteretic switch, so it does what the real thing does
     * inside one window:
     * <ul>
     *   <li><b>off</b> it holds off until |V| reaches the restrike voltage — the cold breakdown
     *       {@code breakdownVolts}, or less while the channel is still hot from its last conduction
     *       (dielectric recovery from {@code hotVolts}, time constant {@code recoverySeconds});</li>
     *   <li><b>on</b> it is an Ayrton arc {@code V = fallVolts + columnWatts/I} (a negative V–I curve)
     *       plus {@code extraOhms} of whatever the path crosses, until the current drops below
     *       {@code holdAmps} — a capacitor dump fires and quenches (a spark train from a multiplier),
     *       a stiff source keeps it burning (an arc), an AC arc dies and re-ignites every half-cycle.</li>
     * </ul>
     * {@code initialAmps > 0}: the channel is burning at the start of the window (carried over).
     * The per-window firing record is {@link Circuit.Solution#gapStats}.
     */
    record SparkGap(int a, int b, double breakdownVolts, double fallVolts, double columnWatts, double extraOhms,
                    double holdAmps, double recoverySeconds, double hotVolts, double initialAmps) implements Component {

        public SparkGap withNodes(int na, int nb) {
            return new SparkGap(na, nb, breakdownVolts, fallVolts, columnWatts, extraOhms, holdAmps,
                    recoverySeconds, hotVolts, initialAmps);
        }

        /** Below this the column is a glow: its voltage no longer climbs as the current falls. */
        private static final double GLOW_AMPS = 0.015;

        /** Channel resistance (Ayrton secant) at current {@code amps}, plus the path. */
        public double onOhms(double amps) {
            double i = Math.max(Math.abs(amps), 1e-4);
            return Math.max(1e-3, fallVolts / i + columnWatts / (i * Math.max(i, GLOW_AMPS)) + extraOhms);
        }

        /** Restrike voltage {@code sinceOff} seconds after the channel went out (∞ = cold). */
        public double restrikeVolts(double sinceOff) {
            if (!(sinceOff < Double.POSITIVE_INFINITY)) return breakdownVolts;
            double hot = Math.min(breakdownVolts, hotVolts);
            return hot + (breakdownVolts - hot) * (1 - Math.exp(-sinceOff / Math.max(1e-7, recoverySeconds)));
        }
    }

    /** Overflow-safe exponential: linear continuation above e^80 so Newton never sees infinity. */
    static double safeExp(double x) {
        if (x > 80) return Math.exp(80) * (1 + (x - 80));
        return Math.exp(x);
    }
}

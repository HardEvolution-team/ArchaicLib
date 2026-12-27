package com.electrifiedded.archaiclib.haev.api.ree.circuit;

import com.electrifiedded.archaiclib.haev.api.ree.Complex;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.IronMaterial;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A lumped-element circuit solved by Modified Nodal Analysis (MNA). Nodes are integers {@code
 * 0..nodeCount-1} with node {@code 0} as ground. Add {@link Component}s, then solve:
 *
 * <ul>
 *   <li>{@link #solveTransient} — <b>the real simulator</b>: time-domain backward Euler with
 *       Newton–Raphson for exponential semiconductors (see {@link TransientSolver}). Capacitors
 *       charge, inductors and windings resist current change, pulsed sources pulse, rectifiers
 *       ripple. Energy-storage state is carried between calls through the components' initial
 *       conditions and {@link Solution#componentFinalState}.</li>
 *   <li>{@link #solveAC(double)} — steady-state phasor solve at a given frequency (legacy/tests).</li>
 *   <li>{@link #solveDC()} — the DC operating point. Legacy piecewise-linear diodes are iterated to
 *       self-consistency; circuits with physical ({@link Component.ShockleyDiode},
 *       {@link Component.Bjt}) semiconductors are solved by Newton through the transient engine.</li>
 *   <li>{@link #solveRectified(double)} — legacy time-sampled average for PWL diode + AC circuits.</li>
 * </ul>
 *
 * <p>MNA layout: the unknown vector is {@code [node voltages 1..N-1, one branch current per voltage
 * source, one per winding branch]}. Ground (node 0) is not an unknown.
 *
 * <p>Every solve returns a {@link Solution} that also carries per-component statistics (mean/RMS
 * voltage and current, average power, peaks) addressed by the index returned from
 * {@link #addComponent}, so a device reads the true current through ITS part — not a guess
 * reconstructed from node voltages.
 */
public final class Circuit {

    /**
     * Leak-to-earth conductance added from every node, siemens ({@code 1e-12 S} = a 1 TΩ leak).
     * Two jobs, one mechanism — the standard SPICE {@code gmin} trick:
     * <ul>
     *   <li><b>Physical:</b> everything leaks a little to ground through air and moisture. A dangling
     *       wire stub or an unwired terminal floats to ground potential through it instead of being
     *       mathematically unconstrained.</li>
     *   <li><b>Numerical:</b> it guarantees the MNA matrix is never singular. Without it, one
     *       isolated wire island (an empty matrix row) made the whole grid's solve return null —
     *       every device read DEAD and the network "turned itself off".</li>
     * </ul>
     */
    private static final double GMIN = 1e-12;

    private int nodeCount;
    private final List<Component> components = new ArrayList<>();
    private final List<Integer> observed = new ArrayList<>();

    public Circuit(int nodeCount) {
        if (nodeCount < 1) throw new IllegalArgumentException("need at least the ground node");
        this.nodeCount = nodeCount;
    }

    public Circuit add(Component c) {
        components.add(c);
        return this;
    }

    /** Add a component and return its index, for {@link Solution}'s per-component statistics. */
    public int addComponent(Component c) {
        components.add(c);
        return components.size() - 1;
    }

    // ---- magnetic coupling between windings ----

    private final Map<Long, Double> mutuals = new java.util.HashMap<>();
    /** Windings whose couplings are given by {@link #couple}; any other goes by its core id. */
    private final java.util.BitSet explicit = new java.util.BitSet();
    /** Weighted sums of component currents followed through the window (ampere-turns of a core). */
    record CurrentSum(int[] comps, double[] weights) {}
    final List<CurrentSum> currentSums = new java.util.ArrayList<>();

    /** From here on only {@link #couple} links windings, not a shared {@code coreId}. */
    public void useExplicitCoupling(int comp) { explicit.set(comp); }

    /** Mutual inductance (H, signed) between two winding components. */
    public void couple(int compA, int compB, double henries) {
        explicit.set(compA);
        explicit.set(compB);
        mutuals.put(pair(compA, compB), henries);
    }

    double mutual(int i, int j) {
        if (explicit.get(i) || explicit.get(j)) return mutuals.getOrDefault(pair(i, j), 0.0);
        Component.WindingBranch a = (Component.WindingBranch) components.get(i), b = (Component.WindingBranch) components.get(j);
        return a.coreId() == b.coreId() ? a.mutual(b) : 0;
    }

    private static long pair(int a, int b) { return ((long) Math.min(a, b) << 32) | Math.max(a, b); }

    /** Follow Σ weight·current of some components; read it back with {@link Solution#currentSumPeak}. */
    public int addCurrentSum(int[] comps, double[] weights) {
        currentSums.add(new CurrentSum(comps, weights));
        return currentSums.size() - 1;
    }

    /**
     * Give every galvanically separate part (the secondary side of a transformer) a weak path to the
     * reference node, as damp air and dust do. Without it the part's potential is undefined.
     */
    public void tieIslands(double ohms) {
        int[] p = new int[nodeCount];
        for (int i = 0; i < nodeCount; i++) p[i] = i;
        boolean[] used = new boolean[nodeCount];
        for (Component c : components) {
            int[] t = switch (c) {
                case Component.Resistor r -> new int[]{r.a(), r.b()};
                case Component.Capacitor r -> new int[]{r.a(), r.b()};
                case Component.Inductor r -> new int[]{r.a(), r.b()};
                case Component.VoltageSource v -> new int[]{v.pos(), v.neg()};
                case Component.CurrentSource s -> new int[]{s.from(), s.to()};
                case Component.WindingBranch w -> new int[]{w.a(), w.b()};
                case Component.Diode d -> new int[]{d.anode(), d.cathode()};
                case Component.ShockleyDiode d -> new int[]{d.anode(), d.cathode()};
                case Component.TransistorNpn q -> new int[]{q.collector(), q.base(), q.emitter()};
                case Component.Bjt q -> new int[]{q.collector(), q.base(), q.emitter()};
                case Component.SparkGap g -> new int[0];
            };
            for (int n : t) if (n >= 0 && n < nodeCount) { used[n] = true; p[root(p, n)] = root(p, t[0]); }
        }
        java.util.Set<Integer> done = new java.util.HashSet<>();
        done.add(root(p, 0));
        for (int n = 1; n < p.length; n++) {
            if (used[n] && done.add(root(p, n))) addComponent(new Component.Resistor(n, 0, ohms));
        }
    }

    private static int root(int[] p, int i) {
        while (p[i] != i) i = p[i] = p[p[i]];
        return i;
    }

    public int componentCount() { return components.size(); }

    public Component component(int index) { return components.get(index); }

    public int nodeCount() { return nodeCount; }

    /**
     * Mark a node whose voltage waveform should be recorded, so {@link Solution#voltageAcross} gives
     * the true RMS between any two observed nodes (device terminals). Unobserved node pairs fall back
     * to the difference of means. Small circuits observe everything automatically.
     */
    public void observe(int node) {
        if (node > 0) observed.add(node);
    }

    /**
     * Allocate a fresh internal node and return its index. Lets a device model an element that needs
     * a hidden node — e.g. a Thevenin source (ideal EMF in series with an output resistance) — during
     * a device's {@code stamp}. Safe to call before solving; the matrix is sized when the solve runs.
     */
    public int newInternalNode() {
        return nodeCount++;
    }

    /** Whether the circuit contains any diode (so the AC path must time-sample rather than phasor). */
    public boolean hasDiodes() {
        for (Component c : components) {
            if (c instanceof Component.Diode || c instanceof Component.TransistorNpn
                    || c instanceof Component.ShockleyDiode || c instanceof Component.Bjt
                    || c instanceof Component.SparkGap) return true;
        }
        return false;
    }

    private boolean hasPhysicalSemiconductors() {
        for (Component c : components) {
            if (c instanceof Component.ShockleyDiode || c instanceof Component.Bjt) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Public solve entry points
    // ------------------------------------------------------------------

    /**
     * Time-domain simulation of the window {@code [endTime − window, endTime]} seconds (absolute
     * times, so a source's phase is continuous between consecutive calls).
     *
     * @param legacyFrequencyHz the frequency at which waveform-less {@link Component.VoltageSource}s
     *                          are driven as sines (0 = they are DC)
     * @param warmStart         the previous call's {@link Solution#finalUnknowns()} (Newton starts
     *                          there, which also keeps bistable circuits in their current state);
     *                          ignored if null or sized differently
     */
    public Solution solveTransient(double endTime, double window, double legacyFrequencyHz, double[] warmStart) {
        TransientSolver ts = new TransientSolver(this, components, nodeCount, legacyFrequencyHz, false);
        return ts.run(endTime, window, warmStart, observedArray());
    }

    private int[] observedArray() {
        int[] out = new int[observed.size()];
        for (int i = 0; i < out.length; i++) out[i] = observed.get(i);
        return out;
    }

    /** Steady-state AC phasor solve at {@code frequencyHz}. */
    public Solution solveAC(double frequencyHz) {
        double omega = 2.0 * Math.PI * frequencyHz;
        Complex[] x = stampAndSolve(omega, null, null);
        return Solution.phasor(this, nodeCount, x, omega);
    }

    /**
     * DC operating point. Legacy PWL diodes are iterated: each pass assumes an on/off state per diode
     * (a resistance), solves the linear system, then re-checks each diode's bias and flips
     * inconsistent ones, repeating until stable. Physical semiconductors go through Newton.
     */
    public Solution solveDC() {
        if (hasPhysicalSemiconductors()) {
            TransientSolver ts = new TransientSolver(this, components, nodeCount, 0, true);
            return ts.run(0, 1e6, null, observedArray());
        }
        return Solution.phasor(this, nodeCount, solveDCRaw(null), 0);
    }

    /**
     * Time-sampled solve for a diode circuit driven by AC: a phasor solve can't switch diodes, so we
     * step the source sinusoids through one full period, run the diode-iterating DC solve at each
     * instant, and combine — node voltages as the <b>time average</b> (the DC level a meter reads off
     * a rectifier), source branch currents as <b>RMS</b>. Legacy; the transient solve supersedes it.
     */
    public Solution solveRectified(double frequencyHz) {
        boolean hasDiode = false;
        for (Component c : components) if (c instanceof Component.Diode) { hasDiode = true; break; }
        List<Component.VoltageSource> vs = voltageSources();
        if (!hasDiode || vs.isEmpty()) return solveDC();

        final int SAMPLES = 64;
        int unknowns = (nodeCount - 1) + vs.size();
        double[] sumV = new double[nodeCount];
        double[] sumI2 = new double[vs.size()];
        int taken = 0;
        for (int k = 0; k < SAMPLES; k++) {
            double phase = 2.0 * Math.PI * k / SAMPLES;
            double s = Math.sin(phase);
            double[] override = new double[vs.size()];
            for (int j = 0; j < vs.size(); j++) override[j] = vs.get(j).volts().re * s;
            Complex[] x = solveDCRaw(override);
            if (x == null) continue;
            taken++;
            for (int n = 1; n < nodeCount; n++) sumV[n] += x[n - 1].re;
            for (int j = 0; j < vs.size(); j++) {
                double i = x[(nodeCount - 1) + j].re;
                sumI2[j] += i * i;
            }
        }
        if (taken == 0) return Solution.invalid(this, nodeCount);

        Complex[] avg = new Complex[unknowns];
        for (int n = 1; n < nodeCount; n++) avg[n - 1] = Complex.real(sumV[n] / taken);
        for (int j = 0; j < vs.size(); j++) avg[(nodeCount - 1) + j] = Complex.real(Math.sqrt(sumI2[j] / taken));
        Solution sol = Solution.phasor(this, nodeCount, avg, 0);
        sol.windingCountOverride = 0;
        return sol;
    }

    /**
     * The diode-iterating DC solve, returning the raw unknown vector (or null if singular). If
     * {@code sourceOverride} is non-null it supplies each voltage source's instantaneous value (in
     * source order), replacing its configured EMF — used by {@link #solveRectified} to step AC.
     */
    private Complex[] solveDCRaw(double[] sourceOverride) {
        List<Component.Diode> diodes = new ArrayList<>();
        for (Component c : components) if (c instanceof Component.Diode d) diodes.add(d);
        List<Component.TransistorNpn> transistors = new ArrayList<>();
        for (Component c : components) if (c instanceof Component.TransistorNpn t) transistors.add(t);

        boolean[] conducting = new boolean[diodes.size()];
        boolean[] transistorOn = new boolean[transistors.size()];

        Complex[] x = null;
        for (int iter = 0; iter < 40; iter++) {
            double[] diodeR = new double[diodes.size()];
            for (int i = 0; i < diodes.size(); i++) {
                diodeR[i] = conducting[i] ? diodes.get(i).onResistance() : diodes.get(i).offResistance();
            }
            x = stampAndSolve(0.0, new DiodeState(diodes, diodeR, transistors, transistorOn), sourceOverride);
            if (x == null) break;

            boolean changed = false;
            for (int i = 0; i < diodes.size(); i++) {
                Component.Diode d = diodes.get(i);
                double across = nodeVoltage(x, d.anode()) - nodeVoltage(x, d.cathode());
                boolean shouldConduct = across > d.forwardDrop();
                if (shouldConduct != conducting[i]) {
                    conducting[i] = shouldConduct;
                    changed = true;
                }
            }
            for (int i = 0; i < transistors.size(); i++) {
                Component.TransistorNpn t = transistors.get(i);
                boolean shouldConduct = nodeVoltage(x, t.base()) - nodeVoltage(x, t.emitter()) > t.forwardDrop();
                if (shouldConduct != transistorOn[i]) { transistorOn[i] = shouldConduct; changed = true; }
            }
            if (!changed) break;
        }
        return x;
    }

    // ------------------------------------------------------------------
    // MNA assembly (phasor / legacy DC)
    // ------------------------------------------------------------------

    List<Component.VoltageSource> voltageSources() {
        List<Component.VoltageSource> vs = new ArrayList<>();
        for (Component c : components) if (c instanceof Component.VoltageSource v) vs.add(v);
        return vs;
    }

    List<Component.WindingBranch> windingBranches() {
        List<Component.WindingBranch> ws = new ArrayList<>();
        for (Component c : components) if (c instanceof Component.WindingBranch w) ws.add(w);
        return ws;
    }

    private record DiodeState(List<Component.Diode> diodes, double[] resistance,
                              List<Component.TransistorNpn> transistors, boolean[] transistorOn) {}

    private Complex[] stampAndSolve(double omega, DiodeState diodeState, double[] sourceOverride) {
        List<Component.VoltageSource> vsources = voltageSources();
        List<Component.WindingBranch> windings = windingBranches();
        int nodeUnknowns = nodeCount - 1;
        int size = nodeUnknowns + vsources.size() + windings.size();
        if (size == 0) return new Complex[0];

        ComplexLinearSystem sys = new ComplexLinearSystem(size);

        Complex gmin = Complex.real(GMIN);
        for (int n = 1; n < nodeCount; n++) sys.add(n - 1, n - 1, gmin);

        for (Component c : components) {
            switch (c) {
                case Component.Resistor r    -> stampAdmittance(sys, r.a(), r.b(), r.admittance(omega));
                case Component.Inductor l    -> stampAdmittance(sys, l.a(), l.b(), l.admittance(omega));
                case Component.Capacitor cap -> stampAdmittance(sys, cap.a(), cap.b(), cap.admittance(omega));
                case Component.CurrentSource cs -> stampCurrentSource(sys, cs.from(), cs.to(), cs.amps());
                case Component.VoltageSource ignored  -> { /* stamped below */ }
                case Component.WindingBranch ignored  -> { /* stamped below */ }
                case Component.Diode ignored          -> { /* handled after, needs iteration state */ }
                case Component.TransistorNpn ignored  -> { /* handled after, needs iteration state */ }
                // Physical semiconductors in a linear phasor solve: small-signal "off" leakage.
                case Component.ShockleyDiode d -> stampAdmittance(sys, d.anode(), d.cathode(), Complex.real(1e-9));
                // A gap in a phasor solve: a burning arc is its secant resistance, a cold gap is open.
                case Component.SparkGap g -> stampAdmittance(sys, g.a(), g.b(),
                        Complex.real(g.initialAmps() > 0 ? 1.0 / g.onOhms(g.initialAmps()) : 1e-12));
                case Component.Bjt q -> {
                    stampAdmittance(sys, q.base(), q.emitter(), Complex.real(1e-9));
                    stampAdmittance(sys, q.collector(), q.emitter(), Complex.real(1e-9));
                }
            }
        }

        if (diodeState != null) {
            for (int i = 0; i < diodeState.diodes().size(); i++) {
                Component.Diode d = diodeState.diodes().get(i);
                double r = diodeState.resistance()[i];
                stampAdmittance(sys, d.anode(), d.cathode(), Complex.real(1.0 / r));
                if (r <= d.onResistance() * 1.0001) {
                    Complex ioff = Complex.real(d.forwardDrop() / r);
                    stampCurrentSource(sys, d.cathode(), d.anode(), ioff);
                }
            }
        } else {
            for (Component c : components) {
                if (c instanceof Component.Diode d) {
                    stampAdmittance(sys, d.anode(), d.cathode(), Complex.real(1.0 / d.offResistance()));
                }
            }
        }

        for (int i = 0; diodeState != null && i < diodeState.transistors().size(); i++) {
            Component.TransistorNpn t = diodeState.transistors().get(i);
            if (diodeState.transistorOn()[i]) {
                double gbe = 1.0 / Math.max(1e-6, t.baseResistance());
                stampAdmittance(sys, t.base(), t.emitter(), Complex.real(gbe));
                stampCurrentSource(sys, t.emitter(), t.base(), Complex.real(t.forwardDrop() * gbe));
                double gm = Math.min(1e6, Math.max(0, t.beta()) * gbe);
                stampVccs(sys, t.collector(), t.emitter(), t.base(), t.emitter(), gm);
            } else {
                stampAdmittance(sys, t.base(), t.emitter(), Complex.real(1.0 / t.offResistance()));
                stampAdmittance(sys, t.collector(), t.emitter(), Complex.real(1.0 / t.offResistance()));
            }
        }

        for (int k = 0; k < vsources.size(); k++) {
            Component.VoltageSource v = vsources.get(k);
            int branch = (nodeCount - 1) + k;
            Complex volts = sourceOverride != null ? Complex.real(sourceOverride[k]) : v.volts();
            stampVoltageSource(sys, v.pos(), v.neg(), branch, volts);
        }

        // Winding branches: V_a - V_b = (R + jωL)·I_self + Σ jωM·I_other (same core).
        int wBase = (nodeCount - 1) + vsources.size();
        for (int k = 0; k < windings.size(); k++) {
            Component.WindingBranch w = windings.get(k);
            int branch = wBase + k;
            int ra = w.a() - 1, rb = w.b() - 1;
            if (ra >= 0) { sys.add(ra, branch, Complex.ONE);          sys.add(branch, ra, Complex.ONE); }
            if (rb >= 0) { sys.add(rb, branch, Complex.ONE.negate()); sys.add(branch, rb, Complex.ONE.negate()); }
            sys.add(branch, branch, Complex.of(w.ohms(), omega * w.henries()).negate());
            for (int j = 0; j < windings.size(); j++) {
                if (j == k) continue;
                Component.WindingBranch other = windings.get(j);
                if (other.coreId() != w.coreId()) continue;
                double m = w.mutual(other);
                sys.add(branch, wBase + j, Complex.J.multiply(omega * m).negate());
            }
        }

        return sys.solve();
    }

    private void stampAdmittance(ComplexLinearSystem sys, int a, int b, Complex y) {
        int ra = a - 1, rb = b - 1;
        if (ra >= 0) sys.add(ra, ra, y);
        if (rb >= 0) sys.add(rb, rb, y);
        if (ra >= 0 && rb >= 0) {
            sys.add(ra, rb, y.negate());
            sys.add(rb, ra, y.negate());
        }
    }

    private void stampCurrentSource(ComplexLinearSystem sys, int from, int to, Complex amps) {
        int rf = from - 1, rt = to - 1;
        if (rf >= 0) sys.addRhs(rf, amps.negate());
        if (rt >= 0) sys.addRhs(rt, amps);
    }

    private void stampVccs(ComplexLinearSystem sys, int from, int to, int ctrlPos, int ctrlNeg, double gm) {
        int rf = from - 1, rt = to - 1, rp = ctrlPos - 1, rn = ctrlNeg - 1;
        Complex g = Complex.real(gm);
        if (rf >= 0 && rp >= 0) sys.add(rf, rp, g);
        if (rf >= 0 && rn >= 0) sys.add(rf, rn, g.negate());
        if (rt >= 0 && rp >= 0) sys.add(rt, rp, g.negate());
        if (rt >= 0 && rn >= 0) sys.add(rt, rn, g);
    }

    private void stampVoltageSource(ComplexLinearSystem sys, int pos, int neg, int branch, Complex volts) {
        int rp = pos - 1, rn = neg - 1;
        if (rp >= 0) {
            sys.add(rp, branch, Complex.ONE);
            sys.add(branch, rp, Complex.ONE);
        }
        if (rn >= 0) {
            sys.add(rn, branch, Complex.ONE.negate());
            sys.add(branch, rn, Complex.ONE.negate());
        }
        sys.addRhs(branch, volts);
    }

    private static double nodeVoltage(Complex[] x, int node) {
        return node == 0 ? 0.0 : x[node - 1].re;
    }

    // ------------------------------------------------------------------
    // Solution view
    // ------------------------------------------------------------------

    /**
     * A solved operating point. Two flavours behind one API:
     * <ul>
     *   <li><b>phasor</b> (AC / DC / rectified-average): exact complex node voltages;</li>
     *   <li><b>transient</b>: statistics over the simulated window — node means, true RMS between
     *       observed nodes, per-component mean/RMS/peak current and voltage, mean power, and the
     *       end-of-window energy-storage state.</li>
     * </ul>
     * Magnitude queries ({@link #voltageAcross}, {@link #sourceCurrent}, {@link #windingCurrent})
     * mean "effective value" in both: |phasor| or true RMS.
     */
    /** Firing record of one spark gap over a window; see {@link Solution#gapStats}. */
    public record GapStats(int fires, double onFraction, double energyJ, double maxPulseJ, double peakAmps,
                           boolean onAtEnd, double ampsAtEnd, double seconds) {
        /** Breakdowns per second. */
        public double rateHz() { return seconds > 0 ? fires / seconds : 0; }

        /** Mean channel power over the window, W. */
        public double watts() { return seconds > 0 ? energyJ / seconds : 0; }
    }

    public static final class Solution {
        private enum Kind { INVALID, PHASOR, TRANSIENT }

        private final Kind kind;
        private final Circuit circuit;
        private final int nodeCount;
        // Phasor
        private final Complex[] x;
        private final double omega;
        int windingCountOverride = -1;
        // Transient
        private final double[] finalX;
        private final TransientSolver.Stats stats;
        private final double[] finalState;
        private final Map<Integer, Integer> seriesIndex;
        private final double[][] series;
        private final int steps;
        private final double simulatedSeconds;
        private final double windowSeconds;
        private final double stepSeconds;

        private Solution(Kind kind, Circuit circuit, int nodeCount, Complex[] x, double omega,
                         double[] finalX, TransientSolver.Stats stats, double[] finalState,
                         Map<Integer, Integer> seriesIndex, double[][] series,
                         int steps, double simulatedSeconds, double windowSeconds, double stepSeconds) {
            this.kind = kind;
            this.circuit = circuit;
            this.nodeCount = nodeCount;
            this.x = x;
            this.omega = omega;
            this.finalX = finalX;
            this.stats = stats;
            this.finalState = finalState;
            this.seriesIndex = seriesIndex;
            this.series = series;
            this.steps = steps;
            this.simulatedSeconds = simulatedSeconds;
            this.windowSeconds = windowSeconds;
            this.stepSeconds = stepSeconds;
        }

        static Solution phasor(Circuit c, int nodeCount, Complex[] x, double omega) {
            return new Solution(x == null ? Kind.INVALID : Kind.PHASOR, c, nodeCount, x, omega,
                    null, null, null, Collections.emptyMap(), null, 1, 0, 0, 0);
        }

        static Solution invalid(Circuit c, int nodeCount) {
            return new Solution(Kind.INVALID, c, nodeCount, null, 0, null, null, null,
                    Collections.emptyMap(), null, 0, 0, 0, 0);
        }

        static Solution empty(Circuit c, int nodeCount) {
            return phasor(c, nodeCount, new Complex[0], 0);
        }

        static Solution ofTransient(Circuit c, int nodeCount, double[] finalX, TransientSolver.Stats stats,
                                  double[] finalState, Map<Integer, Integer> seriesIndex, double[][] series,
                                  int steps, double simulated, double window, double dt) {
            return new Solution(Kind.TRANSIENT, c, nodeCount, null, 0, finalX, stats, finalState,
                    seriesIndex, series, steps, simulated, window, dt);
        }

        public boolean isValid() { return kind != Kind.INVALID; }

        public boolean isTransient() { return kind == Kind.TRANSIENT; }

        /** Whether this solution carries per-winding branch currents (the rectified average does not). */
        public boolean hasWindingCurrents() {
            if (!isValid()) return false;
            int n = windingCountOverride >= 0 ? windingCountOverride : circuit.windingBranches().size();
            return n > 0;
        }

        /** Unknown vector at the end of a transient window, for the next call's warm start. */
        public double[] finalUnknowns() { return finalX == null ? null : finalX.clone(); }

        /** Time steps taken (transient), 1 otherwise. */
        public int steps() { return steps; }

        /** Simulated seconds (≤ the requested window when the step budget compressed it). */
        public double simulatedSeconds() { return simulatedSeconds; }

        /** The real-time window this solve represents, seconds. */
        public double windowSeconds() { return windowSeconds; }

        public double stepSeconds() { return stepSeconds; }

        /** Largest magnitude (with its sign) of a sum added by {@link Circuit#addCurrentSum}. */
        public double currentSumPeak(int k) { return stats == null || k >= stats.sumPeak.length ? 0 : stats.sumPeak[k]; }

        public double currentSumMean(int k) { return stats == null || k >= stats.sumMean.length ? 0 : stats.sumMean[k]; }

        /** Recorded samples of a transient window. */
        public int samples() { return stats == null || stats.weights == null ? 0 : stats.weights.length; }

        /** V(a) − V(b) at one recorded sample (0 where a node was not observed). */
        public double voltageAt(int a, int b, int sample) {
            double[] sa = seriesOf(a), sb = seriesOf(b);
            return (sa == null ? 0 : sa[sample]) - (sb == null ? 0 : sb[sample]);
        }

        /** Complex node voltage (phasor), or the window-mean voltage (transient). Ground is zero. */
        public Complex voltage(int node) {
            if (node <= 0 || node >= nodeCount) return Complex.ZERO;
            if (kind == Kind.TRANSIENT) return Complex.real(stats.nodeSum[node]);
            if (x == null || node - 1 >= x.length) return Complex.ZERO;
            return x[node - 1];
        }

        public double voltageReal(int node) {
            return voltage(node).re;
        }

        /** Effective voltage across two nodes: |phasor| or true RMS (transient, observed nodes). */
        public double voltageAcross(int a, int b) {
            if (kind == Kind.TRANSIENT) {
                double[] sa = seriesOf(a), sb = seriesOf(b);
                if ((sa != null || a == 0) && (sb != null || b == 0)) {
                    int n = sa != null ? sa.length : sb != null ? sb.length : 0;
                    if (n == 0) return 0;
                    double sum = 0, total = 0;
                    for (int i = 0; i < n; i++) {
                        double d = (sa == null ? 0 : sa[i]) - (sb == null ? 0 : sb[i]);
                        double w = stats.weights == null ? 1 : stats.weights[i];
                        sum += d * d * w;
                        total += w;
                    }
                    return Math.sqrt(sum / total);
                }
                return Math.abs(stats.nodeSum[clampNode(a)] - stats.nodeSum[clampNode(b)]);
            }
            return voltage(a).subtract(voltage(b)).abs();
        }

        /** Signed mean (DC component) of V(a) − V(b). Zero for a pure AC phasor. */
        public double voltageMean(int a, int b) {
            if (kind == Kind.TRANSIENT) return stats.nodeSum[clampNode(a)] - stats.nodeSum[clampNode(b)];
            if (kind == Kind.PHASOR && omega > 0) return 0;
            return voltage(a).subtract(voltage(b)).re;
        }

        /** Peak |V(a) − V(b)| over the window (√2·|phasor| for AC). */
        public double voltagePeak(int a, int b) {
            if (kind == Kind.TRANSIENT) {
                double[] sa = seriesOf(a), sb = seriesOf(b);
                if ((sa != null || a == 0) && (sb != null || b == 0)) {
                    int n = sa != null ? sa.length : sb != null ? sb.length : 0;
                    double peak = 0;
                    for (int i = 0; i < n; i++) {
                        peak = Math.max(peak, Math.abs((sa == null ? 0 : sa[i]) - (sb == null ? 0 : sb[i])));
                    }
                    return peak;
                }
                return Math.abs(voltageMean(a, b));
            }
            double mag = voltage(a).subtract(voltage(b)).abs();
            return omega > 0 ? mag * Math.sqrt(2) : mag;
        }

        private int clampNode(int n) { return n <= 0 || n >= nodeCount ? 0 : n; }

        private double[] seriesOf(int node) {
            Integer k = seriesIndex.get(node);
            return k == null ? null : series[k];
        }

        /** Branch current through the k-th voltage source (phasor, or RMS as a real number). */
        public Complex sourceCurrent(int k) {
            if (!isValid()) return Complex.ZERO;
            int idx = nthIndex(Component.VoltageSource.class, k);
            if (idx < 0) return Complex.ZERO;
            if (kind == Kind.TRANSIENT) return Complex.real(stats.sumI2[idx]);
            int vsCount = circuit.voltageSources().size();
            if (k >= vsCount || x == null || (nodeCount - 1) + k >= x.length) return Complex.ZERO;
            return x[(nodeCount - 1) + k];
        }

        /** Branch current through the k-th winding branch (phasor, or RMS as a real number). */
        public Complex windingCurrent(int k) {
            if (!hasWindingCurrents()) return Complex.ZERO;
            int idx = nthIndex(Component.WindingBranch.class, k);
            if (idx < 0) return Complex.ZERO;
            if (kind == Kind.TRANSIENT) return Complex.real(stats.sumI2[idx]);
            int pos = (nodeCount - 1) + circuit.voltageSources().size() + k;
            return x == null || pos >= x.length ? Complex.ZERO : x[pos];
        }

        private int nthIndex(Class<? extends Component> type, int k) {
            int seen = 0;
            for (int i = 0; i < circuit.componentCount(); i++) {
                if (type.isInstance(circuit.component(i))) {
                    if (seen == k) return i;
                    seen++;
                }
            }
            return -1;
        }

        // --------------------------------------------------------------
        // Per-component statistics
        // --------------------------------------------------------------

        /** True-RMS current through component {@code idx} (entering at its first terminal). */
        public double componentCurrentRms(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return stats.sumI2[idx];
            return phasorCurrent(idx).abs();
        }

        /** Mean (DC) current through component {@code idx}. */
        public double componentCurrentMean(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return stats.sumI[idx];
            return omega > 0 ? 0 : phasorCurrent(idx).re;
        }

        /** Peak |current| through component {@code idx}. */
        public double componentCurrentPeak(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return stats.peakI[idx];
            double m = phasorCurrent(idx).abs();
            return omega > 0 ? m * Math.sqrt(2) : m;
        }

        /** True-RMS voltage across component {@code idx}. */
        public double componentVoltageRms(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return stats.sumV2[idx];
            return phasorVoltage(idx).abs();
        }

        /** Mean voltage across component {@code idx} (first terminal minus second). */
        public double componentVoltageMean(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return stats.sumV[idx];
            return omega > 0 ? 0 : phasorVoltage(idx).re;
        }

        /** Peak |voltage| across component {@code idx}. */
        public double componentVoltagePeak(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return stats.peakV[idx];
            double m = phasorVoltage(idx).abs();
            return omega > 0 ? m * Math.sqrt(2) : m;
        }

        /** Mean power ABSORBED by component {@code idx}, watts (negative = delivering). */
        public double componentPower(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return stats.sumP[idx];
            Complex v = phasorVoltage(idx), i = phasorCurrent(idx);
            return v.re * i.re + v.im * i.im; // Re(V·I*)
        }

        /**
         * End-of-window energy-storage state: capacitor voltage, inductor/winding current. For a
         * phasor solve, the DC value (a steady-state capacitor voltage / inductor current).
         */
        public double componentFinalState(int idx) {
            if (!validIndex(idx)) return 0;
            if (kind == Kind.TRANSIENT) return finalState[idx];
            Component c = circuit.component(idx);
            if (c instanceof Component.Capacitor) return phasorVoltage(idx).re;
            return phasorCurrent(idx).re;
        }

        private boolean validIndex(int idx) {
            return isValid() && idx >= 0 && idx < circuit.componentCount()
                    && (kind != Kind.TRANSIENT || idx < finalState.length);
        }

        private Complex nodeV(int node) { return voltage(node); }

        private Complex phasorVoltage(int idx) {
            return switch (circuit.component(idx)) {
                case Component.Resistor r -> nodeV(r.a()).subtract(nodeV(r.b()));
                case Component.Capacitor c -> nodeV(c.a()).subtract(nodeV(c.b()));
                case Component.Inductor l -> nodeV(l.a()).subtract(nodeV(l.b()));
                case Component.VoltageSource v -> nodeV(v.pos()).subtract(nodeV(v.neg()));
                case Component.CurrentSource s -> nodeV(s.from()).subtract(nodeV(s.to()));
                case Component.WindingBranch w -> nodeV(w.a()).subtract(nodeV(w.b()));
                case Component.Diode d -> nodeV(d.anode()).subtract(nodeV(d.cathode()));
                case Component.ShockleyDiode d -> nodeV(d.anode()).subtract(nodeV(d.cathode()));
                case Component.TransistorNpn t -> nodeV(t.collector()).subtract(nodeV(t.emitter()));
                case Component.Bjt q -> nodeV(q.collector()).subtract(nodeV(q.emitter()));
                case Component.SparkGap g -> nodeV(g.a()).subtract(nodeV(g.b()));
            };
        }

        private Complex phasorCurrent(int idx) {
            Component c = circuit.component(idx);
            Complex v = phasorVoltage(idx);
            return switch (c) {
                case Component.Resistor r -> v.multiply(r.admittance(omega));
                case Component.Capacitor cap -> v.multiply(cap.admittance(omega));
                case Component.Inductor l -> v.multiply(l.admittance(omega));
                case Component.VoltageSource vs -> {
                    int k = kthOf(Component.VoltageSource.class, idx);
                    yield sourceCurrent(k);
                }
                case Component.WindingBranch w -> {
                    int k = kthOf(Component.WindingBranch.class, idx);
                    yield windingCurrent(k);
                }
                case Component.CurrentSource s -> s.amps();
                case Component.Diode d -> {
                    double vd = v.re;
                    yield Complex.real(vd > d.forwardDrop() ? (vd - d.forwardDrop()) / d.onResistance()
                            : vd / d.offResistance());
                }
                case Component.ShockleyDiode d -> Complex.real(d.current(v.re));
                case Component.TransistorNpn t -> Complex.ZERO;
                case Component.Bjt q -> Complex.ZERO;
                case Component.SparkGap g -> v.multiply(Complex.real(g.initialAmps() > 0 ? 1.0 / g.onOhms(g.initialAmps()) : 1e-12));
            };
        }

        /**
         * What a {@link Component.SparkGap} did over the simulated window: breakdowns (fires), the
         * fraction of time it conducted, energy released in the channel, the largest single pulse,
         * whether it is still burning at the end and its current there. Null if not a gap or not a
         * transient solve.
         */
        public GapStats gapStats(int idx) {
            if (kind != Kind.TRANSIENT || !validIndex(idx) || !(circuit.component(idx) instanceof Component.SparkGap)) return null;
            return stats.gap(idx, simulatedSeconds);
        }

        private int kthOf(Class<? extends Component> type, int idx) {
            int k = 0;
            for (int i = 0; i < idx; i++) if (type.isInstance(circuit.component(i))) k++;
            return k;
        }
    }
}

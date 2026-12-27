package com.electrifiedded.archaiclib.haev.api.ree.circuit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Time-domain circuit simulation: backward-Euler companion models for every energy-storage element
 * and Newton–Raphson (with SPICE junction-voltage limiting) for every exponential semiconductor.
 * This is what makes the REE a real circuit simulator rather than a steady-state calculator:
 *
 * <ul>
 *   <li>a capacitor charges with its true RC time constant and keeps its charge between solves;</li>
 *   <li>an inductor/winding resists current change ({@code L·dI/dt}) and couples to its neighbours on
 *       the same core through {@code M·dI/dt} — a transformer transforms AC and does nothing on DC,
 *       with no special case;</li>
 *   <li>diodes, LEDs and transistors follow their exponential I–V curves, so rectifiers ripple,
 *       LEDs show their real knee voltage and a transistor saturates as a switch;</li>
 *   <li>a pulsed source actually pulses and an AC source actually crosses zero.</li>
 * </ul>
 *
 * <p>Backward Euler is chosen over trapezoidal on purpose: it is L-stable, so a step far larger than a
 * circuit's time constant (a 1 µF·100 Ω net stepped at 10 ms) lands exactly on the correct settled
 * value instead of ringing — the solver never has to know the circuit's time constants.
 *
 * <p><b>Cost control.</b> A purely linear circuit's matrix is constant for a given step, so it is
 * factored once and each step is a back-substitution. The step count is capped by a flop budget; if
 * the window at the needed resolution does not fit, only its <em>last</em> part is simulated (the
 * quasi-periodic steady state), trading slow-state real-time accuracy for server tick time.
 */
final class TransientSolver {

    /** Samples per period of the fastest time-varying source. */
    static final int SAMPLES_PER_PERIOD = 64;
    /** Steps used to resolve a DC grid that holds energy-storage state. */
    static final int DC_STATE_STEPS = 20;
    /** Steps for a DC grid with a spark gap: resolves a multiplier's spark train up to ~kHz. */
    static final int GAP_STEPS = 400;
    /** Width of a spark's current pulse (streamer to quench), s. */
    static final double SPARK_PULSE_S = 5e-7;
    static final int MAX_STEPS = 4000;
    /** Rough flop budget per solve (~10–20 ms of JIT-compiled dense algebra, worst case). */
    static final double FLOP_BUDGET = 2.0e7;
    private static final int MAX_NEWTON = 80;
    /** Time-step halvings allowed per step when Newton struggles (dt / 32). */
    private static final int MAX_SPLIT = 5;
    /** Largest Newton update (V/A) still accepted as a solution at the finest split. */
    private static final double ACCEPT_DELTA = 0.05;
    private static final double GMIN = 1e-12;
    private static final double ABS_TOL_V = 1e-6;
    private static final double REL_TOL = 1e-4;

    private final Circuit circuit;
    private final List<Component> comps;
    private final int nodeCount;
    private final int nodeUnknowns;
    private final int size;
    private final int[] branchOf;       // component index -> branch unknown index, or -1
    private final List<Integer> vsources = new ArrayList<>();
    private final List<Integer> windings = new ArrayList<>();
    private final boolean nonlinear;
    private final double legacyFrequency;
    /** Solve every source at its steady-state (DC/average) value — the DC operating point. */
    private final boolean dcOnly;

    // Energy-storage state (per component index): capacitor voltage, inductor/winding current.
    private final double[] state;
    // Junction state for Newton limiting (per component index): [vd] or [vbe, vbc].
    private final double[][] junction;
    // Legacy piecewise-linear device states.
    private final boolean[] pwlOn;
    // Spark gaps: conducting, current estimate for the Ayrton secant, time it went out, voltage
    // after the last committed step, energy of the pulse in progress.
    private final boolean[] gapOn;
    private final double[] gapAmps, gapOffAt, gapPrevV, gapPulseJ;
    private final boolean hasGaps;
    private Stats gapStats;

    private final Map<Double, double[][]> baseCache = new HashMap<>();
    private final Map<Double, RealLU> luCache = new HashMap<>();

    // Low-rank Newton. Every nonlinear element touches the MNA system only through one or two
    // "ports" (node-pair difference vectors u): its Jacobian is U·C·Uᵀ with a tiny block C and its
    // companion current is U·q. So J = A + U·C·Uᵀ, where A (everything linear) is constant for a
    // step size: A is factored ONCE per dt and every Newton iteration is a Woodbury update of rank
    // r = #ports — O(n·r + r³) instead of a fresh O(n³) factorization of the whole matrix.
    /** Nonlinear elements: component index, first port, port count. */
    private final int[] nlComp, nlPort, nlPorts;
    /** Port p: rows of its + and − node (−1 = ground). */
    private final int[] portA, portB;
    private final int ports;
    /** Per-port Jacobian row inside its element's block, and companion current. */
    private final double[][] portC;
    private final double[] portQ;
    private final Map<Double, LowRank> lowRankCache = new HashMap<>();
    private final boolean useLowRank;
    /** Debug: cross-check every low-rank solve against the dense one. */
    private static final boolean CHECK = Boolean.getBoolean("haev.reeCheck");

    TransientSolver(Circuit circuit, List<Component> comps, int nodeCount, double legacyFrequency,
                    boolean dcOnly) {
        this.dcOnly = dcOnly;
        this.circuit = circuit;
        this.comps = comps;
        this.nodeCount = nodeCount;
        this.nodeUnknowns = nodeCount - 1;
        this.legacyFrequency = legacyFrequency;
        this.branchOf = new int[comps.size()];
        java.util.Arrays.fill(branchOf, -1);
        for (int i = 0; i < comps.size(); i++) {
            if (comps.get(i) instanceof Component.VoltageSource) vsources.add(i);
        }
        for (int i = 0; i < comps.size(); i++) {
            if (comps.get(i) instanceof Component.WindingBranch) windings.add(i);
        }
        int next = nodeUnknowns;
        for (int i : vsources) branchOf[i] = next++;
        for (int i : windings) branchOf[i] = next++;
        this.size = next;

        boolean nl = false;
        state = new double[comps.size()];
        junction = new double[comps.size()][];
        pwlOn = new boolean[comps.size()];
        gapOn = new boolean[comps.size()];
        gapAmps = new double[comps.size()];
        gapOffAt = new double[comps.size()];
        gapPrevV = new double[comps.size()];
        gapPulseJ = new double[comps.size()];
        boolean gaps = false;
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            switch (c) {
                case Component.Capacitor cap -> state[i] = cap.initialVolts();
                case Component.Inductor l -> state[i] = l.initialAmps();
                case Component.WindingBranch w -> state[i] = w.initialAmps();
                case Component.ShockleyDiode d -> { nl = true; junction[i] = new double[]{0}; }
                case Component.Bjt q -> { nl = true; junction[i] = new double[]{0, 0}; }
                case Component.Diode d -> nl = true;
                case Component.TransistorNpn t -> nl = true;
                case Component.SparkGap g -> {
                    nl = true;
                    gaps = true;
                    gapOn[i] = g.initialAmps() > 0;
                    gapAmps[i] = Math.max(g.holdAmps(), g.initialAmps());
                    gapOffAt[i] = Double.NEGATIVE_INFINITY;
                }
                default -> {}
            }
        }
        this.nonlinear = nl;
        this.hasGaps = gaps;

        int ne = 0, np = 0;
        for (Component c : comps) {
            int k = portCount(c);
            if (k > 0) { ne++; np += k; }
        }
        nlComp = new int[ne]; nlPort = new int[ne]; nlPorts = new int[ne];
        portA = new int[np]; portB = new int[np];
        int e = 0, p = 0;
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            int k = portCount(c);
            if (k == 0) continue;
            nlComp[e] = i; nlPort[e] = p; nlPorts[e] = k;
            int[][] nodes = switch (c) {
                case Component.ShockleyDiode d -> new int[][]{{d.anode(), d.cathode()}};
                case Component.Diode d -> new int[][]{{d.anode(), d.cathode()}};
                case Component.SparkGap g -> new int[][]{{g.a(), g.b()}};
                case Component.Bjt q -> new int[][]{{q.collector(), q.emitter()}, {q.base(), q.emitter()}};
                case Component.TransistorNpn t -> new int[][]{{t.base(), t.emitter()}, {t.collector(), t.emitter()}};
                default -> throw new IllegalStateException();
            };
            for (int[] nd : nodes) {
                portA[p] = nd[0] > 0 && nd[0] < nodeCount ? nd[0] - 1 : -1;
                portB[p] = nd[1] > 0 && nd[1] < nodeCount ? nd[1] - 1 : -1;
                p++;
            }
            e++;
        }
        ports = np;
        portC = new double[np][2];
        portQ = new double[np];
        useLowRank = nl && np > 0 && np <= Math.max(4, size * 3 / 5);
    }

    private static int portCount(Component c) {
        return switch (c) {
            case Component.ShockleyDiode d -> 1;
            case Component.Diode d -> 1;
            case Component.SparkGap g -> 1;
            case Component.Bjt q -> 2;
            case Component.TransistorNpn t -> 2;
            default -> 0;
        };
    }

    // ------------------------------------------------------------------
    // Planning
    // ------------------------------------------------------------------

    /** Highest frequency any source drives (0 = everything is DC). */
    double fastestFrequency() {
        if (dcOnly) return 0;
        double f = 0;
        for (int i : vsources) {
            Component.VoltageSource v = (Component.VoltageSource) comps.get(i);
            if (v.waveform() != null) {
                if (v.waveform().isTimeVarying()) f = Math.max(f, v.waveform().frequencyHz());
            } else if (legacyFrequency > 0) {
                f = Math.max(f, legacyFrequency);
            }
        }
        return f;
    }

    boolean hasState() {
        for (Component c : comps) {
            if (c instanceof Component.Capacitor || c instanceof Component.Inductor) return true;
            if (c instanceof Component.WindingBranch w && w.henries() > 0) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Run
    // ------------------------------------------------------------------

    Circuit.Solution run(double endTime, double window, double[] warmStart, int[] observedNodes) {
        if (size == 0) return Circuit.Solution.empty(circuit, nodeCount);
        double f = fastestFrequency();
        double dt;
        int need, perPeriod = SAMPLES_PER_PERIOD;
        if (f > 0) {
            // A slow pulse train still has sharp, short pulses: never coarser than a DC window with a gap.
            perPeriod = SAMPLES_PER_PERIOD * (int) Math.max(1, Math.ceil(GAP_STEPS / (window * f * SAMPLES_PER_PERIOD)));
            dt = 1.0 / (f * perPeriod);
            need = (int) Math.ceil(window / dt - 1e-9);
        } else if (hasGaps) {
            need = GAP_STEPS;
            dt = window / need;
        } else if (hasState()) {
            need = DC_STATE_STEPS;
            dt = window / need;
        } else {
            need = 1;
            dt = window;
        }
        double m = size;
        double nnz = m * m;
        if (!nonlinear) {
            RealLU lu = luCache.computeIfAbsent(dt, k -> RealLU.factor(baseMatrix(k)));
            if (lu != null) nnz = lu.solveCost();
        } else if (useLowRank) {
            LowRank lr = lowRankCache.computeIfAbsent(dt, this::lowRank);
            if (lr.ok) nnz = lr.lu.solveCost();
        }
        double perStep = !nonlinear ? nnz + 4.0 * comps.size()
                : useLowRank ? 4.0 * (3 * nnz + 4 * m * ports + ports * (double) ports * ports / 3.0)
                : 4.0 * m * m * m / 3.0;
        int maxSteps = (int) Math.max(1, Math.min(MAX_STEPS, FLOP_BUDGET / Math.max(1, perStep)));
        int steps = Math.max(1, Math.min(need, maxSteps));
        double span = steps * dt;
        int statsFrom = 0;
        if (f > 0) {
            int periods = steps / perPeriod;
            if (periods >= 1) statsFrom = steps - periods * perPeriod;
        }
        // Step lengths. Where current in a coil is switched on or off, everything of interest (the kick,
        // the pulse in the neighbouring coil) is over in microseconds: that step is cut into ever longer
        // ones from the edge on, all of them after it.
        double[] dts = new double[steps], sampleAt = new double[steps];
        java.util.Arrays.fill(dts, dt);
        java.util.Arrays.fill(sampleAt, Double.NaN);
        if (!dcOnly && !windings.isEmpty()) {
            boolean[] cut = new boolean[steps];
            int cuts = 0;
            for (int k = 0; k < steps; k++) {
                cut[k] = f == 0 ? k == 0 && disturbed(warmStart, endTime - span, dt)
                        : f <= EDGE_MAX_HZ && edge(endTime - span + k * dt, dt);
                if (cut[k]) cuts++;
            }
            if (cuts > 0) {
                int from = statsFrom, n = 0;
                dts = new double[steps + cuts * EDGE_HALVINGS];
                sampleAt = new double[dts.length];
                for (int k = 0; k < steps; k++) {
                    if (k == from) statsFrom = n;
                    for (int q = 0; q <= (cut[k] ? EDGE_HALVINGS : 0); q++) {
                        dts[n] = !cut[k] ? dt : dt / (1 << (q == 0 ? EDGE_HALVINGS : EDGE_HALVINGS - q + 1));
                        sampleAt[n++] = cut[k] ? endTime - span + (k + 1) * dt : Double.NaN;
                    }
                }
                steps = dts.length;
            }
        }
        int statsSteps = steps - statsFrom;

        // Observed-node series (for true RMS of an arbitrary node pair).
        int[] observed = observedNodes;
        if (observed == null || observed.length == 0) {
            if ((long) nodeCount * statsSteps <= 200_000) {
                observed = new int[Math.max(0, nodeCount - 1)];
                for (int i = 1; i < nodeCount; i++) observed[i - 1] = i;
            } else {
                observed = new int[0];
            }
        }
        Map<Integer, Integer> seriesIndex = new HashMap<>();
        double[][] series = new double[observed.length][];
        for (int k = 0; k < observed.length; k++) {
            if (observed[k] <= 0 || observed[k] >= nodeCount || seriesIndex.containsKey(observed[k])) continue;
            seriesIndex.put(observed[k], k);
            series[k] = new double[statsSteps];
        }

        Stats stats = new Stats(comps.size(), nodeCount);
        stats.weights = java.util.Arrays.copyOfRange(dts, statsFrom, steps);
        stats.sums(circuit.currentSums);
        double[] x = new double[size];
        if (warmStart != null && warmStart.length == size) System.arraycopy(warmStart, 0, x, 0, size);
        seedJunctions(x);
        gapStats = stats;

        double t = endTime - span;
        for (int i = 0; i < comps.size(); i++) {
            if (comps.get(i) instanceof Component.SparkGap g) gapPrevV[i] = v(x, g.a()) - v(x, g.b());
        }
        boolean ok = true;
        for (int k = 1; k <= steps; k++) {
            double h = dts[k - 1];
            sourceTime = sampleAt[k - 1];
            Step r = advance(x, t, h, 0);
            if (r == null) { ok = false; break; }
            // A gap that breaks down within the step conducts from there on: solving the step again with
            // the channel lit keeps the open-circuit voltage it never reached out of the records. A lit
            // channel follows its current within some 50 µs, so in a longer step it settles.
            if (hasGaps && r.dt == h && (fireGaps(r.x, t + h) | (h > CHANNEL_LAG_S && settleChannels(r.x)))) {
                for (int q = 0; q < 10; q++) {
                    Step lit = advance(x, t, h, 0);
                    if (lit == null || lit.dt != h) break;
                    r = lit;
                    if (!(settleChannels(r.x) | fireGaps(r.x, t + h))) break;
                }
            }
            // Element currents use the state BEFORE the final (sub)step is committed.
            if (k > statsFrom) {
                int s = k - statsFrom - 1;
                stats.weight = h;
                accumulate(stats, r.x, r.dt);
                stats.endSample();
                for (Map.Entry<Integer, Integer> e : seriesIndex.entrySet()) {
                    series[e.getValue()][s] = r.x[e.getKey() - 1];
                }
            }
            commitState(r.x, r.dt, t + h);
            x = r.x;
            t += h;
        }
        if (!ok) return Circuit.Solution.invalid(circuit, nodeCount);

        double[] finalState = new double[comps.size()];
        System.arraycopy(state, 0, finalState, 0, state.length);
        for (int i = 0; i < comps.size(); i++) {
            if (!(comps.get(i) instanceof Component.SparkGap)) continue;
            closePulse(i);
            stats.gapOnAtEnd[i] = gapOn[i];
            stats.gapAmpsEnd[i] = gapOn[i] ? gapAmps[i] : 0;
            finalState[i] = gapOn[i] ? gapAmps[i] : 0;
        }
        return Circuit.Solution.ofTransient(circuit, nodeCount, x, stats.finish(), finalState,
                seriesIndex, series, steps, span, window, dt);
    }

    /** The first DC step is halved this many times at an edge (10 ms → 2.4 µs). */
    private static final int EDGE_HALVINGS = 12;

    /** Pulse trains up to this frequency get their edges resolved. */
    private static final double EDGE_MAX_HZ = 100;
    /** Moment the sources are read at within a cut step (NaN: its own end). */
    private double sourceTime = Double.NaN;

    /**
     * Light the dark gap furthest over its (recovering) strength. Only that one: it takes the voltage off
     * the gaps beside it, which break down only if the next solution still leaves them enough.
     */
    private boolean fireGaps(double[] x, double tEnd) {
        int best = -1;
        double over = 1;
        for (int i = 0; i < comps.size(); i++) {
            if (!(comps.get(i) instanceof Component.SparkGap g) || gapOn[i]) continue;
            double q = Math.abs(v(x, g.a()) - v(x, g.b())) / Math.max(1e-9, g.restrikeVolts(sinceOff(i, tEnd)));
            if (q >= over) { over = q; best = i; }
        }
        if (best < 0) return false;
        Component.SparkGap g = (Component.SparkGap) comps.get(best);
        return tryFire(best, g, Math.abs(v(x, g.a()) - v(x, g.b())), tEnd);
    }

    private double sinceOff(int i, double tEnd) {
        return gapOffAt[i] == Double.NEGATIVE_INFINITY ? Double.POSITIVE_INFINITY : tEnd - gapOffAt[i];
    }

    /** Thermal lag of an arc channel. */
    private static final double CHANNEL_LAG_S = 5e-5;

    /** Let the lit channels follow their current; false once they hold still. */
    private boolean settleChannels(double[] x) {
        boolean moved = false;
        for (int i = 0; i < comps.size(); i++) {
            if (!(comps.get(i) instanceof Component.SparkGap g) || !gapOn[i]) continue;
            double ac = Math.abs(v(x, g.a()) - v(x, g.b())) * gapConductance(i, g);
            if (ac <= g.holdAmps() || Math.abs(ac / gapAmps[i] - 1) < 0.1) continue;
            gapAmps[i] = ac;
            moved = true;
        }
        return moved;
    }

    /** Whether a square wave switches within a step. */
    private boolean edge(double t, double dt) {
        for (int i : vsources) {
            Waveform w = ((Component.VoltageSource) comps.get(i)).waveform();
            if (w != null && w.shape() == Waveform.Shape.SQUARE && w.valueAt(t) != w.valueAt(t + dt)) return true;
        }
        return false;
    }

    /** Whether the window starts with a jump: its first step lands away from where the last one ended. */
    private boolean disturbed(double[] warm, double t0, double dt) {
        if (hasGaps || warm == null || warm.length != size) return true;
        double[] st = state.clone();
        double[][] j = copyJunctions();
        boolean[] pwl = pwlOn.clone();
        seedJunctions(warm);
        Step s = advance(warm.clone(), t0, dt, 0);
        System.arraycopy(st, 0, state, 0, st.length);
        restoreJunctions(j);
        System.arraycopy(pwl, 0, pwlOn, 0, pwl.length);
        if (s == null) return true;
        double scale = 1e-3;
        for (double v : warm) scale = Math.max(scale, Math.abs(v));
        for (int i = 0; i < size; i++) if (Math.abs(s.x[i] - warm[i]) > 0.02 * scale) return true;
        return false;
    }

    /** Initial junction guesses from the warm start so Newton starts near last tick's point. */
    private void seedJunctions(double[] x) {
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            if (c instanceof Component.ShockleyDiode d) {
                junction[i][0] = v(x, d.anode()) - v(x, d.cathode());
            } else if (c instanceof Component.Bjt q) {
                double p = q.pnp() ? -1 : 1;
                junction[i][0] = p * (v(x, q.base()) - v(x, q.emitter()));
                junction[i][1] = p * (v(x, q.base()) - v(x, q.collector()));
            } else if (c instanceof Component.Diode d) {
                pwlOn[i] = v(x, d.anode()) - v(x, d.cathode()) > d.forwardDrop();
            } else if (c instanceof Component.TransistorNpn q) {
                pwlOn[i] = v(x, q.base()) - v(x, q.emitter()) > q.forwardDrop();
            }
        }
    }

    /** A solved (sub)step: the unknowns and the length of its final, not-yet-committed sub-step. */
    private record Step(double[] x, double dt) {}

    /**
     * One backward-Euler step from {@code x} at time {@code t} to {@code t+dt}. On Newton failure the
     * step is split in two (up to 3 levels) — a hard switching edge gets finer resolution locally.
     * The first half is committed here; the returned final sub-step is committed by the caller.
     */
    private Step advance(double[] x, double t, double dt, int depth) {
        double[] saved = state.clone();
        double[][] savedJ = copyJunctions();
        boolean[] savedPwl = pwlOn.clone();
        double[] r = newtonStep(x, t + dt, dt);
        if (r != null) return new Step(r, dt);
        if (depth >= MAX_SPLIT) {
            // Out of refinement: accept the best iterate if it is close to a solution (millivolts
            // at this tiny step) rather than invalidating the whole window over one switching edge.
            if (best != null && bestDelta < ACCEPT_DELTA) {
                double[] b = best;
                updateJunctions(b);
                updatePwl(b);
                return new Step(b, dt);
            }
            return null;
        }
        System.arraycopy(saved, 0, state, 0, state.length);
        restoreJunctions(savedJ);
        System.arraycopy(savedPwl, 0, pwlOn, 0, pwlOn.length);
        Step mid = advance(x, t, dt / 2, depth + 1);
        if (mid == null) return null;
        commitState(mid.x, mid.dt, t + dt / 2);
        return advance(mid.x, t + dt / 2, dt / 2, depth + 1);
    }

    private double[][] copyJunctions() {
        double[][] c = new double[junction.length][];
        for (int i = 0; i < junction.length; i++) c[i] = junction[i] == null ? null : junction[i].clone();
        return c;
    }

    private void restoreJunctions(double[][] c) {
        for (int i = 0; i < junction.length; i++) if (c[i] != null) junction[i] = c[i].clone();
    }

    /** Newton–Raphson for one time point. Returns the converged unknowns or null. */
    private double[] newtonStep(double[] x0, double tNext, double dt) {
        double[] rhsBase = baseRhs(tNext, dt);
        if (!nonlinear) {
            RealLU lu = luCache.computeIfAbsent(dt, k -> RealLU.factor(baseMatrix(k)));
            if (lu == null) return null;
            double[] r = lu.solve(rhsBase);
            return allFinite(r) ? r : null;
        }
        double[][] base = baseCache.computeIfAbsent(dt, this::baseMatrix);
        best = null;
        bestDelta = Double.POSITIVE_INFINITY;
        double[] r = newtonCore(base, rhsBase, x0, 0, null, MAX_NEWTON, tNext, dt);
        if (r != null) return r;
        return pseudoTransient(base, rhsBase, x0, tNext, dt);
    }

    /**
     * Newton with a backtracking line search on the true residual. With {@code gp > 0} every node
     * also gets a conductance {@code gp} to its previous value {@code xprev} (a pseudo-capacitor),
     * which makes the system well-posed for the pseudo-transient continuation.
     */
    private double[] newtonCore(double[][] base0, double[] rhs0, double[] x0, double gp, double[] xprev,
                                int maxIter, double tNext, double dt) {
        double[][] base = base0;
        double[] rhsBase = rhs0;
        if (gp > 0) {
            base = new double[size][];
            for (int i = 0; i < size; i++) base[i] = base0[i].clone();
            rhsBase = rhs0.clone();
            for (int n = 0; n < nodeUnknowns; n++) {
                base[n][n] += gp;
                rhsBase[n] += gp * xprev[n];
            }
        }
        LowRank fast = gp == 0 && useLowRank ? lowRankCache.computeIfAbsent(dt, this::lowRank) : null;
        if (fast != null && !fast.ok) fast = null;
        double[] x = x0.clone();
        double r0 = fast != null ? fast.residual(rhsBase, x) : residual(base, rhsBase, x);
        for (int iter = 0; iter < maxIter; iter++) {
            double[] xn = fast != null ? fast.solve(rhsBase) : null;
            if (xn == null) xn = denseSolve(base, rhsBase);
            else if (CHECK) checkAgainstDense(base, rhsBase, xn);
            if (xn == null || !allFinite(xn)) return null;
            if (gp == 0) {
                double delta = 0;
                for (int k = 0; k < size; k++) delta = Math.max(delta, Math.abs(xn[k] - x[k]));
                if (delta < bestDelta) { bestDelta = delta; best = xn.clone(); }
            }

            if (close(x, xn)) {
                boolean limited = updateJunctions(xn);
                boolean pwlChanged = updatePwl(xn);
                if (!limited && !pwlChanged) return xn;
                x = xn;
                r0 = fast != null ? fast.residual(rhsBase, x) : residual(base, rhsBase, x);
                continue;
            }

            double alpha = 1;
            double[] xt = xn;
            double rt = Double.POSITIVE_INFINITY;
            double[] jBefore = junctionSnapshot();
            for (int ls = 0; ls < 12; ls++) {
                xt = new double[size];
                for (int k = 0; k < size; k++) xt[k] = x[k] + alpha * (xn[k] - x[k]);
                restoreJunctionSnapshot(jBefore);
                updateJunctions(xt);
                rt = fast != null ? fast.residual(rhsBase, xt) : residual(base, rhsBase, xt);
                if (rt <= (1 - 1e-4 * alpha) * r0 || !Double.isFinite(r0)) break;
                alpha *= 0.5;
            }
            updatePwl(xt);
            x = xt;
            r0 = rt;
        }
        return null;
    }

    /**
     * Pseudo-transient continuation for a regenerative edge. A switching latch or multivibrator has
     * no solution near its old state at the new time point — in a real circuit the jump happens in
     * nanoseconds through the transistors' parasitic capacitances. Here every node gets a pseudo
     * capacitance to its previous value; the system is walked in pseudo-time (large coupling first,
     * then relaxed geometrically) until it lands on the true solution of the step.
     */
    private double[] pseudoTransient(double[][] base, double[] rhs, double[] x0, double tNext, double dt) {
        double[] saved = junctionSnapshot();
        boolean[] savedPwl = pwlOn.clone();
        double[] x = x0.clone();
        double gp = 1.0;
        for (int k = 0; k < 400; k++) {
            double[] xs = newtonCore(base, rhs, x, gp, x, 40, tNext, dt);
            if (xs == null) {
                gp *= 8;
                if (gp > 1e8) break;
                continue;
            }
            x = xs;
            gp *= 0.35;
            if (gp < 1e-9) {
                double[] fin = newtonCore(base, rhs, x, 0, null, 40, tNext, dt);
                if (fin != null) return fin;
                gp = 1e-6;
            }
        }
        restoreJunctionSnapshot(saved);
        System.arraycopy(savedPwl, 0, pwlOn, 0, pwlOn.length);
        return null;
    }

    /**
     * Residual of the nonlinear system at {@code x}: every nonlinear element re-linearized AT x
     * (its companion model is exact there), so {@code A(x)·x − b(x)} is the true KCL/branch error.
     */
    private double residual(double[][] base, double[] rhsBase, double[] x) {
        double[] saved = junctionSnapshot();
        setJunctionsExact(x);
        double[][] a = new double[size][];
        for (int i = 0; i < size; i++) a[i] = base[i].clone();
        double[] b = rhsBase.clone();
        stampNonlinear(a, b);
        restoreJunctionSnapshot(saved);
        double sum = 0;
        for (int i = 0; i < size; i++) {
            double r = -b[i];
            double[] row = a[i];
            for (int k = 0; k < size; k++) r += row[k] * x[k];
            sum += r * r;
        }
        return Math.sqrt(sum);
    }

    /** Junction voltages taken straight from {@code x} (no limiting) — for residual evaluation. */
    private void setJunctionsExact(double[] x) {
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            if (c instanceof Component.ShockleyDiode d) {
                junction[i][0] = v(x, d.anode()) - v(x, d.cathode());
            } else if (c instanceof Component.Bjt q) {
                double p = q.pnp() ? -1 : 1;
                junction[i][0] = p * (v(x, q.base()) - v(x, q.emitter()));
                junction[i][1] = p * (v(x, q.base()) - v(x, q.collector()));
            }
        }
    }

    private double[] junctionSnapshot() {
        double[] out = new double[comps.size() * 2];
        for (int i = 0; i < comps.size(); i++) {
            if (junction[i] == null) continue;
            out[2 * i] = junction[i][0];
            if (junction[i].length > 1) out[2 * i + 1] = junction[i][1];
        }
        return out;
    }

    private void restoreJunctionSnapshot(double[] snap) {
        for (int i = 0; i < comps.size(); i++) {
            if (junction[i] == null) continue;
            junction[i][0] = snap[2 * i];
            if (junction[i].length > 1) junction[i][1] = snap[2 * i + 1];
        }
    }

    /** The best (smallest-update) iterate of the last failed Newton solve, and its update size. */
    private double[] best;
    private double bestDelta;

    private static boolean allFinite(double[] v) {
        for (double d : v) if (!Double.isFinite(d)) return false;
        return true;
    }

    private boolean close(double[] a, double[] b) {
        for (int i = 0; i < size; i++) {
            double tol = ABS_TOL_V + REL_TOL * Math.max(Math.abs(a[i]), Math.abs(b[i]));
            if (Math.abs(a[i] - b[i]) > tol) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Stamping
    // ------------------------------------------------------------------

    private double[][] baseMatrix(double dt) {
        double[][] a = new double[size][size];
        for (int n = 0; n < nodeUnknowns; n++) a[n][n] += GMIN;
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            switch (c) {
                case Component.Resistor r -> conductance(a, r.a(), r.b(), r.ohms() == 0 ? 1e12 : 1.0 / r.ohms());
                case Component.Capacitor cap -> conductance(a, cap.a(), cap.b(), cap.farads() / dt);
                case Component.Inductor l -> conductance(a, l.a(), l.b(),
                        l.henries() <= 0 ? 1e9 : Math.min(1e9, dt / l.henries()));
                case Component.VoltageSource vs -> incidence(a, vs.pos(), vs.neg(), branchOf[i]);
                case Component.WindingBranch w -> {
                    int br = branchOf[i];
                    incidence(a, w.a(), w.b(), br);
                    a[br][br] -= w.ohms() + w.henries() / dt;
                    for (int j : windings) {
                        if (j == i) continue;
                        double mut = circuit.mutual(i, j);
                        if (mut != 0) a[br][branchOf[j]] -= mut / dt;
                    }
                }
                default -> {}
            }
        }
        return a;
    }

    private double[] baseRhs(double tNext, double dt) {
        double[] b = new double[size];
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            switch (c) {
                case Component.Capacitor cap -> {
                    double ieq = cap.farads() / dt * state[i];
                    inject(b, cap.a(), ieq);
                    inject(b, cap.b(), -ieq);
                }
                case Component.Inductor l -> {
                    inject(b, l.a(), -state[i]);
                    inject(b, l.b(), state[i]);
                }
                case Component.CurrentSource cs -> {
                    inject(b, cs.from(), -cs.amps().re);
                    inject(b, cs.to(), cs.amps().re);
                }
                case Component.VoltageSource vs -> b[branchOf[i]] = sourceValue(vs, Double.isNaN(sourceTime) ? tNext : sourceTime);
                case Component.WindingBranch w -> {
                    double rhs = -w.henries() / dt * state[i];
                    for (int j : windings) {
                        if (j == i) continue;
                        double mut = circuit.mutual(i, j);
                        rhs -= mut / dt * state[j];
                    }
                    b[branchOf[i]] = rhs;
                }
                default -> {}
            }
        }
        return b;
    }

    double sourceValue(Component.VoltageSource vs, double t) {
        if (dcOnly) return vs.volts().re;
        if (vs.waveform() != null) return vs.waveform().valueAt(t);
        if (legacyFrequency > 0) {
            return Math.sqrt(2) * vs.volts().abs()
                    * Math.sin(2 * Math.PI * legacyFrequency * t + vs.volts().arg());
        }
        return vs.volts().re;
    }

    /**
     * The companion model of nonlinear element {@code e} at the current junction / switch state,
     * in its port basis: Jacobian rows into {@link #portC}, companion currents into {@link #portQ}.
     * Its stamp is {@code A += Σ u_k·C_kl·u_lᵀ}, {@code b += Σ u_k·q_k}.
     */
    private void portStamp(int e) {
        int i = nlComp[e], p = nlPort[e];
        double[] c0 = portC[p];
        c0[0] = 0; c0[1] = 0;
        portQ[p] = 0;
        if (nlPorts[e] > 1) { portC[p + 1][0] = 0; portC[p + 1][1] = 0; portQ[p + 1] = 0; }
        switch (comps.get(i)) {
            case Component.ShockleyDiode d -> {
                double vd = junction[i][0];
                double g = d.conductance(vd) + GMIN;
                c0[0] = g;
                portQ[p] = -(d.current(vd) - g * vd);
            }
            case Component.SparkGap g -> c0[0] = gapConductance(i, g);
            case Component.Diode d -> {
                double r = pwlOn[i] ? d.onResistance() : d.offResistance();
                c0[0] = 1.0 / r;
                if (pwlOn[i]) portQ[p] = d.forwardDrop() / r;
            }
            case Component.TransistorNpn t -> {
                // ports: (b−e), (c−e)
                if (pwlOn[i]) {
                    double gbe = 1.0 / Math.max(1e-6, t.baseResistance());
                    c0[0] = gbe;
                    portQ[p] = t.forwardDrop() * gbe;
                    portC[p + 1][0] = Math.min(1e6, Math.max(0, t.beta()) * gbe);
                } else {
                    c0[0] = 1.0 / t.offResistance();
                    portC[p + 1][1] = 1.0 / t.offResistance();
                }
            }
            case Component.Bjt q -> {
                // Ebers–Moll linearized at the (limited) junctions; ports: (c−e), (b−e).
                double vbe = junction[i][0], vbc = junction[i][1];
                double pp = q.pnp() ? -1 : 1;
                double is = q.saturationCurrent();
                double ef = Component.safeExp(vbe / Component.VT), er = Component.safeExp(vbc / Component.VT);
                double iF = is * (ef - 1), iR = is * (er - 1);
                double gf = is * ef / Component.VT + GMIN, gr = is * er / Component.VT + GMIN;
                double kR = 1 + 1 / q.betaR();
                // Terminal currents into c and b, and their sensitivities to vbe (da) and vbc (db).
                double i0c = pp * (iF - iR * kR), i0b = pp * (iF / q.betaF() + iR / q.betaR());
                double dac = pp * gf, dab = pp * gf / q.betaF();
                double dbc = -pp * gr * kR, dbb = pp * gr / q.betaR();
                // vbe = p·u_be, vbc = p·(u_be − u_ce)
                c0[0] = -pp * dbc;
                c0[1] = pp * (dac + dbc);
                portC[p + 1][0] = -pp * dbb;
                portC[p + 1][1] = pp * (dab + dbb);
                portQ[p] = -(i0c - dac * vbe - dbc * vbc);
                portQ[p + 1] = -(i0b - dab * vbe - dbb * vbc);
            }
            default -> {}
        }
    }

    private void stampNonlinear(double[][] a, double[] b) {
        for (int e = 0; e < nlComp.length; e++) {
            portStamp(e);
            int p0 = nlPort[e], np = nlPorts[e];
            for (int k = 0; k < np; k++) {
                int pk = p0 + k;
                double q = portQ[pk];
                if (portA[pk] >= 0) b[portA[pk]] += q;
                if (portB[pk] >= 0) b[portB[pk]] -= q;
                for (int l = 0; l < np; l++) {
                    double c = portC[pk][l];
                    if (c == 0) continue;
                    int pl = p0 + l;
                    outer(a, portA[pk], portB[pk], portA[pl], portB[pl], c);
                }
            }
        }
    }

    /** {@code a += c·(e_ra − e_rb)(e_ca − e_cb)ᵀ}, ground rows/columns (−1) dropped. */
    private static void outer(double[][] a, int ra, int rb, int ca, int cb, double c) {
        if (ra >= 0) {
            if (ca >= 0) a[ra][ca] += c;
            if (cb >= 0) a[ra][cb] -= c;
        }
        if (rb >= 0) {
            if (ca >= 0) a[rb][ca] -= c;
            if (cb >= 0) a[rb][cb] += c;
        }
    }

    private double uDot(int p, double[] x) {
        return (portA[p] >= 0 ? x[portA[p]] : 0) - (portB[p] >= 0 ? x[portB[p]] : 0);
    }

    private double[] denseSolve(double[][] base, double[] rhsBase) {
        double[][] a = new double[size][];
        for (int i = 0; i < size; i++) a[i] = base[i].clone();
        double[] b = rhsBase.clone();
        stampNonlinear(a, b);
        RealLU lu = RealLU.factor(a);
        return lu == null ? null : lu.solve(b);
    }

    private void checkAgainstDense(double[][] base, double[] rhsBase, double[] xn) {
        double[] xd = denseSolve(base, rhsBase);
        if (xd == null) return;
        double err = 0, scale = 1e-6;
        for (int k = 0; k < size; k++) {
            err = Math.max(err, Math.abs(xd[k] - xn[k]));
            scale = Math.max(scale, Math.abs(xd[k]));
        }
        if (err > 1e-6 * scale) {
            throw new IllegalStateException("low-rank solve diverges from dense: " + err + " / " + scale);
        }
    }

    /** Regularizing conductance moved from the nonlinear ports into the factored base. */
    private static final double PORT_G0 = 1e-4;

    private LowRank lowRank(double dt) {
        return new LowRank(baseCache.computeIfAbsent(dt, this::baseMatrix));
    }

    /**
     * The factored linear part for one step size, and the Woodbury solve on top of it. A port of a
     * nonlinear element may be the only thing tying a node down (a diode chain's middle node), so a
     * small conductance {@link #PORT_G0} is moved from every port into the factored matrix and taken
     * back out in the low-rank correction — algebraically exact, and the base stays well-posed.
     */
    private final class LowRank {
        final boolean ok;
        final RealLU lu;
        /** CSR copy of the unregularized base matrix, for residuals. */
        final int[] rowStart, colIdx;
        final double[] vals;
        /** Z = A'⁻¹·U (one column per port) and S = Uᵀ·Z. */
        final double[][] z;
        final double[][] s;
        /** Per-iteration scratch. */
        final double[] t, sv;
        final double[][] m;
        /** A'⁻¹·b for the last right-hand side seen (one per time step). */
        double[] lastRhs, lastXb;

        LowRank(double[][] base) {
            double[][] reg = new double[size][];
            for (int i = 0; i < size; i++) reg[i] = base[i].clone();
            for (int p = 0; p < ports; p++) outer(reg, portA[p], portB[p], portA[p], portB[p], PORT_G0);
            lu = RealLU.factor(reg);
            int nnz = 0;
            for (double[] row : base) for (double v : row) if (v != 0) nnz++;
            rowStart = new int[size + 1];
            colIdx = new int[nnz];
            vals = new double[nnz];
            int k = 0;
            for (int i = 0; i < size; i++) {
                rowStart[i] = k;
                double[] row = base[i];
                for (int j = 0; j < size; j++) {
                    double v = row[j];
                    if (v != 0) { colIdx[k] = j; vals[k++] = v; }
                }
            }
            rowStart[size] = k;
            z = new double[ports][];
            s = new double[ports][ports];
            t = new double[ports];
            sv = new double[ports];
            m = new double[ports][ports];
            if (lu == null) { ok = false; return; }
            double[] e = new double[size];
            for (int p = 0; p < ports; p++) {
                java.util.Arrays.fill(e, 0);
                if (portA[p] >= 0) e[portA[p]] += 1;
                if (portB[p] >= 0) e[portB[p]] -= 1;
                z[p] = lu.solve(e);
            }
            boolean fin = true;
            for (int a = 0; a < ports; a++) {
                for (int l = 0; l < ports; l++) {
                    s[a][l] = uDot(a, z[l]);
                    fin &= Double.isFinite(s[a][l]);
                }
            }
            ok = fin;
        }

        /** out = A·x (unregularized base). */
        void multiply(double[] x, double[] out) {
            for (int i = 0; i < size; i++) {
                double acc = 0;
                for (int k = rowStart[i]; k < rowStart[i + 1]; k++) acc += vals[k] * x[colIdx[k]];
                out[i] = acc;
            }
        }

        void stampAll() {
            for (int e = 0; e < nlComp.length; e++) portStamp(e);
        }

        /**
         * Solve the system linearized at the current junction state. One step of iterative
         * refinement against the exact sparse residual; null if it still does not hold (the caller
         * then falls back to the dense factorization).
         */
        double[] solve(double[] rhsBase) {
            if (rhsBase != lastRhs) {
                lastXb = lu.solve(rhsBase);
                lastRhs = rhsBase;
            }
            stampAll();
            // M = I + C'·S with C' = C − g0·I (block diagonal).
            for (int e = 0; e < nlComp.length; e++) {
                int p0 = nlPort[e], np = nlPorts[e];
                for (int k = 0; k < np; k++) {
                    int pk = p0 + k;
                    double[] row = m[pk];
                    for (int j = 0; j < ports; j++) {
                        double acc = 0;
                        for (int l = 0; l < np; l++) {
                            double c = portC[pk][l] - (l == k ? PORT_G0 : 0);
                            if (c != 0) acc += c * s[p0 + l][j];
                        }
                        row[j] = (j == pk ? 1 : 0) + acc;
                    }
                }
            }
            RealLU ml = RealLU.factor(m);
            if (ml == null) return null;
            // y0 = A'⁻¹(b + U·q) = xb + Z·q
            double[] x = lastXb.clone();
            for (int p = 0; p < ports; p++) {
                double q = portQ[p];
                if (q == 0) continue;
                double[] zp = z[p];
                for (int i = 0; i < size; i++) x[i] += q * zp[i];
            }
            correct(x, ml);
            double[] r = new double[size];
            double scale = linearResidual(rhsBase, x, r);
            if (maxAbs(r) <= 1e-11 * scale) return x;
            double[] d = lu.solve(r);
            correct(d, ml);
            for (int i = 0; i < size; i++) x[i] += d[i];
            scale = linearResidual(rhsBase, x, r);
            return maxAbs(r) <= 1e-8 * scale ? x : null;
        }

        /** y ← y − Z·M⁻¹·C'·Uᵀ·y : turns A'⁻¹·v into J⁻¹·v. */
        private void correct(double[] y, RealLU ml) {
            for (int p = 0; p < ports; p++) t[p] = uDot(p, y);
            for (int e = 0; e < nlComp.length; e++) {
                int p0 = nlPort[e], np = nlPorts[e];
                for (int k = 0; k < np; k++) {
                    double acc = 0;
                    for (int l = 0; l < np; l++) {
                        acc += (portC[p0 + k][l] - (l == k ? PORT_G0 : 0)) * t[p0 + l];
                    }
                    sv[p0 + k] = acc;
                }
            }
            double[] w = ml.solve(sv);
            for (int p = 0; p < ports; p++) {
                double wp = w[p];
                if (wp == 0) continue;
                double[] zp = z[p];
                for (int i = 0; i < size; i++) y[i] -= wp * zp[i];
            }
        }

        /** r = b + U·q − A·x − U·C·Uᵀ·x at the stamped state; returns the magnitude scale of the terms. */
        private double linearResidual(double[] rhsBase, double[] x, double[] r) {
            multiply(x, r);
            double scale = 1e-30;
            for (int i = 0; i < size; i++) {
                scale = Math.max(scale, Math.max(Math.abs(r[i]), Math.abs(rhsBase[i])));
                r[i] = rhsBase[i] - r[i];
            }
            for (int p = 0; p < ports; p++) t[p] = uDot(p, x);
            for (int e = 0; e < nlComp.length; e++) {
                int p0 = nlPort[e], np = nlPorts[e];
                for (int k = 0; k < np; k++) {
                    int pk = p0 + k;
                    double cx = 0;
                    for (int l = 0; l < np; l++) cx += portC[pk][l] * t[p0 + l];
                    scale = Math.max(scale, Math.max(Math.abs(portQ[pk]), Math.abs(cx)));
                    double f = portQ[pk] - cx;
                    if (portA[pk] >= 0) r[portA[pk]] += f;
                    if (portB[pk] >= 0) r[portB[pk]] -= f;
                }
            }
            return scale;
        }

        /** Nonlinear residual ‖A·x − b − U·(q − C·Uᵀx)‖ with every element re-linearized AT x. */
        double residual(double[] rhsBase, double[] x) {
            double[] saved = junctionSnapshot();
            setJunctionsExact(x);
            stampAll();
            restoreJunctionSnapshot(saved);
            double[] r = new double[size];
            linearResidual(rhsBase, x, r);
            double sum = 0;
            for (double v : r) sum += v * v;
            return Math.sqrt(sum);
        }
    }

    private static double maxAbs(double[] v) {
        double m = 0;
        for (double d : v) m = Math.max(m, Math.abs(d));
        return m;
    }

    private static void add(double[][] a, int row, int node, double val) {
        if (node > 0) a[row][node - 1] += val;
    }

    /** Update junction voltages from a new iterate with pnjlim; true if any was limited. */
    private boolean updateJunctions(double[] x) {
        boolean limited = false;
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            if (c instanceof Component.ShockleyDiode d) {
                double raw = v(x, d.anode()) - v(x, d.cathode());
                double nvt = d.emission() * Component.VT;
                double lim = limitJunction(raw, junction[i][0], nvt, d.saturationCurrent(), d.breakdownVolts());
                if (Math.abs(lim - raw) > 1e-9) limited = true;
                junction[i][0] = lim;
            } else if (c instanceof Component.Bjt q) {
                double p = q.pnp() ? -1 : 1;
                double rawBe = p * (v(x, q.base()) - v(x, q.emitter()));
                double rawBc = p * (v(x, q.base()) - v(x, q.collector()));
                double lBe = limitJunction(rawBe, junction[i][0], Component.VT, q.saturationCurrent(),
                        Double.POSITIVE_INFINITY);
                double lBc = limitJunction(rawBc, junction[i][1], Component.VT, q.saturationCurrent(),
                        Double.POSITIVE_INFINITY);
                if (Math.abs(lBe - rawBe) > 1e-9 || Math.abs(lBc - rawBc) > 1e-9) limited = true;
                junction[i][0] = lBe;
                junction[i][1] = lBc;
            }
        }
        return limited;
    }

    private boolean updatePwl(double[] x) {
        boolean changed = false;
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            boolean on;
            if (c instanceof Component.Diode d) {
                on = v(x, d.anode()) - v(x, d.cathode()) > d.forwardDrop();
            } else if (c instanceof Component.TransistorNpn t) {
                on = v(x, t.base()) - v(x, t.emitter()) > t.forwardDrop();
            } else {
                continue;
            }
            if (on != pwlOn[i]) { pwlOn[i] = on; changed = true; }
        }
        return changed;
    }

    /** SPICE pnjlim, mirrored for the reverse-breakdown knee. */
    static double limitJunction(double vnew, double vold, double nvt, double is, double bv) {
        double vcrit = nvt * Math.log(nvt / (Math.sqrt(2) * is));
        if (vnew > vcrit && Math.abs(vnew - vold) > 2 * nvt) {
            if (vold > 0) {
                double arg = 1 + (vnew - vold) / nvt;
                vnew = arg > 0 ? vold + nvt * Math.log(arg) : vcrit;
            } else {
                vnew = nvt * Math.log(vnew / nvt);
            }
        } else if (Double.isFinite(bv) && vnew < -bv) {
            double rn = -vnew - bv, ro = -vold - bv;
            if (rn > vcrit && Math.abs(rn - ro) > 2 * nvt) {
                if (ro > 0) {
                    double arg = 1 + (rn - ro) / nvt;
                    rn = arg > 0 ? ro + nvt * Math.log(arg) : vcrit;
                } else {
                    rn = nvt * Math.log(rn / nvt);
                }
                vnew = -(rn + bv);
            }
        }
        return vnew;
    }

    private static void conductance(double[][] a, int n1, int n2, double g) {
        int r1 = n1 - 1, r2 = n2 - 1;
        if (r1 >= 0) a[r1][r1] += g;
        if (r2 >= 0) a[r2][r2] += g;
        if (r1 >= 0 && r2 >= 0) { a[r1][r2] -= g; a[r2][r1] -= g; }
    }

    private static void incidence(double[][] a, int pos, int neg, int br) {
        if (pos > 0) { a[pos - 1][br] += 1; a[br][pos - 1] += 1; }
        if (neg > 0) { a[neg - 1][br] -= 1; a[br][neg - 1] -= 1; }
    }

    /** Add {@code amps} of current flowing INTO {@code node} from outside. */
    private static void inject(double[] b, int node, double amps) {
        if (node > 0) b[node - 1] += amps;
    }



    private static double v(double[] x, int node) {
        return node <= 0 || node - 1 >= x.length ? 0 : x[node - 1];
    }

    // ------------------------------------------------------------------
    // State commit + statistics
    // ------------------------------------------------------------------

    private double gapConductance(int i, Component.SparkGap g) {
        return gapOn[i] ? 1.0 / g.onOhms(gapAmps[i]) : GMIN;
    }

    /**
     * The gap state machine, run on every committed step: a conducting channel follows its current
     * (damped secant) and goes out below the holding current; an open one fires when the voltage
     * across it reaches the restrike voltage. A fresh breakdown starts as a hot, low-resistance
     * spark channel so a charged capacitor dumps through it.
     */
    private void stepGap(int i, Component.SparkGap g, double[] x, double dt, double tEnd) {
        double va = v(x, g.a()) - v(x, g.b());
        if (gapOn[i]) {
            double ac = Math.abs(va * gapConductance(i, g));
            double e = ac * dt * 0.5 * (Math.abs(gapPrevV[i]) + Math.abs(va));
            gapPulseJ[i] += e;
            Stats s = gapStats;
            if (s != null) {
                s.gapEnergy[i] += e;
                s.gapOnTime[i] += dt;
                // A capacitor dump is over in well under a step: its true peak is the charge it moved
                // over the real pulse width (~0.5 µs), not the step-averaged current.
                double q = ac * dt;
                boolean first = gapPulseJ[i] == e;
                s.gapPeak[i] = Math.max(s.gapPeak[i], first ? Math.max(ac, q / SPARK_PULSE_S) : ac);
            }
            if (ac < g.holdAmps()) {
                gapOn[i] = false;
                gapOffAt[i] = tEnd;
                closePulse(i);
            } else {
                gapAmps[i] = Math.sqrt(gapAmps[i] * ac);
            }
        } else {
            tryFire(i, g, Math.abs(va), tEnd);
        }
        gapPrevV[i] = va;
    }

    private boolean tryFire(int i, Component.SparkGap g, double volts, double tEnd) {
        if (volts < g.restrikeVolts(sinceOff(i, tEnd))) return false;
        gapOn[i] = true;
        // Streamer to spark: the channel starts at the current the stored charge can drive.
        gapAmps[i] = Math.max(g.holdAmps() * 4, volts / 200.0);
        gapPulseJ[i] = 0;
        gapPrevV[i] = volts;
        if (gapStats != null) gapStats.gapFires[i]++;
        return true;
    }

    private void closePulse(int i) {
        if (gapStats != null) gapStats.gapMaxPulse[i] = Math.max(gapStats.gapMaxPulse[i], gapPulseJ[i]);
        gapPulseJ[i] = 0;
    }

    /** Advance energy-storage state to the solved point {@code x} (a step of {@code dt} ending at {@code tEnd}). */
    private void commitState(double[] x, double dt, double tEnd) {
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            switch (c) {
                case Component.Capacitor cap -> state[i] = v(x, cap.a()) - v(x, cap.b());
                case Component.Inductor l -> state[i] += (l.henries() <= 0 ? 1e9 : Math.min(1e9, dt / l.henries()))
                        * (v(x, l.a()) - v(x, l.b()));
                case Component.WindingBranch w -> state[i] = x[branchOf[i]];
                case Component.SparkGap g -> stepGap(i, g, x, dt, tEnd);
                default -> {}
            }
        }
    }

    /** Element voltage (a→b) and current (entering at a) at the solved point, before commit. */
    private void accumulate(Stats s, double[] x, double dt) {
        for (int n = 1; n < nodeCount; n++) s.nodeSum[n] += x[n - 1] * s.weight;
        for (int i = 0; i < comps.size(); i++) {
            Component c = comps.get(i);
            double va, ib, power;
            switch (c) {
                case Component.Resistor r -> {
                    va = v(x, r.a()) - v(x, r.b());
                    ib = va / (r.ohms() == 0 ? 1e-12 : r.ohms());
                    power = va * ib;
                }
                case Component.Capacitor cap -> {
                    va = v(x, cap.a()) - v(x, cap.b());
                    ib = cap.farads() / dt * (va - state[i]);
                    power = va * ib;
                }
                case Component.Inductor l -> {
                    va = v(x, l.a()) - v(x, l.b());
                    ib = state[i] + (l.henries() <= 0 ? 1e9 : Math.min(1e9, dt / l.henries())) * va;
                    power = va * ib;
                }
                case Component.VoltageSource vs -> {
                    va = v(x, vs.pos()) - v(x, vs.neg());
                    ib = x[branchOf[i]];
                    power = va * ib;
                }
                case Component.CurrentSource cs -> {
                    va = v(x, cs.from()) - v(x, cs.to());
                    ib = cs.amps().re;
                    power = va * ib;
                }
                case Component.WindingBranch w -> {
                    va = v(x, w.a()) - v(x, w.b());
                    ib = x[branchOf[i]];
                    power = va * ib;
                }
                case Component.ShockleyDiode d -> {
                    va = v(x, d.anode()) - v(x, d.cathode());
                    ib = d.current(va);
                    power = va * ib;
                }
                case Component.Diode d -> {
                    va = v(x, d.anode()) - v(x, d.cathode());
                    ib = pwlOn[i] ? (va - d.forwardDrop()) / d.onResistance() : va / d.offResistance();
                    power = va * ib;
                }
                case Component.Bjt q -> {
                    double p = q.pnp() ? -1 : 1;
                    double vb = v(x, q.base()), ve = v(x, q.emitter()), vc = v(x, q.collector());
                    double vbe = p * (vb - ve), vbc = p * (vb - vc);
                    double iF = q.saturationCurrent() * (Component.safeExp(vbe / Component.VT) - 1);
                    double iR = q.saturationCurrent() * (Component.safeExp(vbc / Component.VT) - 1);
                    double icT = p * (iF - iR * (1 + 1 / q.betaR()));
                    double ibT = p * (iF / q.betaF() + iR / q.betaR());
                    va = vc - ve;
                    ib = icT;
                    power = vc * icT + vb * ibT - ve * (icT + ibT);
                }
                case Component.SparkGap g -> {
                    va = v(x, g.a()) - v(x, g.b());
                    ib = va * gapConductance(i, g);
                    power = va * ib;
                }
                case Component.TransistorNpn t -> {
                    double vb = v(x, t.base()), ve = v(x, t.emitter()), vc = v(x, t.collector());
                    double gbe = 1.0 / Math.max(1e-6, t.baseResistance());
                    double ibT = pwlOn[i] ? Math.max(0, (vb - ve - t.forwardDrop()) * gbe) : 0;
                    double icT = pwlOn[i] ? Math.min(1e6, t.beta() * gbe) * (vb - ve - t.forwardDrop())
                            : (vc - ve) / t.offResistance();
                    va = vc - ve;
                    ib = icT;
                    power = va * icT + (vb - ve) * ibT;
                }
            }
            s.add(i, va, ib, power);
        }
    }

    /** Running per-component sums; finished into means/RMS. */
    static final class Stats {
        final double[] sumV, sumV2, sumI, sumI2, sumP, peakV, peakI, nodeSum;
        final int[] gapFires;
        final double[] gapOnTime, gapEnergy, gapMaxPulse, gapPeak, gapAmpsEnd;
        final boolean[] gapOnAtEnd;
        /** Length of the sample being added, of every sample, and their sum. */
        double weight = 1, total;
        double[] weights;
        List<Circuit.CurrentSum> sums = List.of();
        double[] sumPeak = new double[0], sumMean = new double[0], lastI;

        void sums(List<Circuit.CurrentSum> l) {
            sums = l;
            sumPeak = new double[l.size()];
            sumMean = new double[l.size()];
        }

        void endSample() {
            total += weight;
            for (int k = 0; k < sums.size(); k++) {
                Circuit.CurrentSum cs = sums.get(k);
                double v = 0;
                for (int q = 0; q < cs.comps().length; q++) v += cs.weights()[q] * lastI[cs.comps()[q]];
                if (Math.abs(v) > Math.abs(sumPeak[k])) sumPeak[k] = v;
                sumMean[k] += v * weight;
            }
        }

        Stats(int comps, int nodes) {
            gapFires = new int[comps];
            gapOnTime = new double[comps]; gapEnergy = new double[comps]; gapMaxPulse = new double[comps];
            gapPeak = new double[comps]; gapAmpsEnd = new double[comps];
            gapOnAtEnd = new boolean[comps];
            sumV = new double[comps]; sumV2 = new double[comps];
            sumI = new double[comps]; sumI2 = new double[comps];
            sumP = new double[comps]; peakV = new double[comps]; peakI = new double[comps];
            nodeSum = new double[nodes];
            lastI = new double[comps];
        }

        void add(int i, double v, double cur, double p) {
            lastI[i] = cur;
            sumV[i] += v * weight; sumV2[i] += v * v * weight;
            sumI[i] += cur * weight; sumI2[i] += cur * cur * weight;
            sumP[i] += p * weight;
            peakV[i] = Math.max(peakV[i], Math.abs(v));
            peakI[i] = Math.max(peakI[i], Math.abs(cur));
        }

        Circuit.GapStats gap(int i, double seconds) {
            return new Circuit.GapStats(gapFires[i], seconds > 0 ? Math.min(1, gapOnTime[i] / seconds) : 0,
                    gapEnergy[i], gapMaxPulse[i], gapPeak[i], gapOnAtEnd[i], gapAmpsEnd[i], seconds);
        }

        Stats finish() {
            if (!(total > 0)) return this;
            double inv = 1.0 / total;
            for (int k = 0; k < sumMean.length; k++) sumMean[k] *= inv;
            for (int i = 0; i < sumV.length; i++) {
                sumV[i] *= inv; sumV2[i] = Math.sqrt(sumV2[i] * inv);
                sumI[i] *= inv; sumI2[i] = Math.sqrt(sumI2[i] * inv);
                sumP[i] *= inv;
            }
            for (int n = 0; n < nodeSum.length; n++) nodeSum[n] *= inv;
            return this;
        }
    }
}

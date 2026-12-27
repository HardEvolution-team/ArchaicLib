package com.electrifiedded.archaiclib.haev.api.ree.arc;

import com.electrifiedded.archaiclib.haev.api.ree.circuit.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.LongToIntFunction;

/**
 * Electrical discharges of one grid, carried from solve to solve. Pure: works on plain records; the
 * network manager turns {@link #links()} into resistors for the next solve and hands every solved
 * window back to {@link #step}.
 *
 * <h2>Life of a discharge</h2>
 * <ol>
 *   <li><b>Strike.</b> Wherever the solved peak voltage between two bare conductors (or a conductor
 *       and earth) exceeds the breakdown of the path between them — air by the rod-gap law, plus
 *       dielectric hold-off of whatever solid lies in between, plus nothing for conductors such as
 *       water — a streamer bridges it. Every strike is a visible, audible {@link Spark}.</li>
 *   <li><b>Spark or arc.</b> From the next solve on the channel is a {@link Component.SparkGap}
 *       simulated step by step inside the window. If the source can feed it a sustained current it
 *       burns as an {@link Kind#ARC}. A capacitor bank behind a weak supply (multiplier, Marx, stun
 *       gun) instead fires, dumps and quenches over and over — a {@link Kind#PULSED} spark train with
 *       a real repetition rate and energy per pulse, both straight out of the circuit.</li>
 *   <li><b>Burning.</b> The hot channel is a polyline that rises with plume buoyancy, wanders with
 *       turbulence, is pulled straight by its own tension and cannot pass through solid blocks. Its
 *       roots slide along their conductors toward the channel (a Jacob's ladder climbs the horns).
 *       Its length sets its Ayrton resistance, so a stretched arc draws less current until it can no
 *       longer be sustained and goes out — or the voltage across it rises above the breakdown of a
 *       shorter gap and it restrikes there.</li>
 *   <li><b>Contact.</b> Bare conductors of different nodes that physically touch are welded by a
 *       milliohm contact (a short circuit) for as long as they touch.</li>
 * </ol>
 */
public final class Discharges {

    /** Earth reachable from an exposed point: the path to it and the resistance from there to true earth. */
    public record Earth(double x, double y, double z, ArcMedium.Path path, double ohms) {}

    /**
     * A point on a bare conductor. {@code id} is unique within the grid, {@code conductor} is the
     * circuit key the discharge attaches to, {@code body} identifies the continuous piece of metal it
     * is on (a rail made of several spans is one body — arc roots slide along a body), {@code earth}
     * may be null.
     */
    public record Exposed(long id, long conductor, long body, double x, double y, double z, int node, Earth earth, int index) {
        public Exposed(long id, long conductor, long body, double x, double y, double z, int node, Earth earth) {
            this(id, conductor, body, x, y, z, node, earth, 0);
        }

        public Exposed(long id, long conductor, double x, double y, double z, int node, Earth earth) {
            this(id, conductor, conductor, x, y, z, node, earth);
        }

        Exposed withIndex(int i) { return new Exposed(id, conductor, body, x, y, z, node, earth, i); }

        public Exposed withNode(int n) { return new Exposed(id, conductor, body, x, y, z, n, earth); }
    }

    /** Ambient conditions for breakdown. */
    public record Air(double pressurePa, double tempC, double absHumidity) {
        public static final Air STANDARD = new Air(ArcPhysics.P0, 20, 11);
    }

    /** Solved peak voltage |V(a) − V(b)| over the window (node 0 = earth / reference). */
    public interface Voltages { double peak(int a, int b); }

    /** The world between two points. */
    public interface Probe {
        ArcMedium.Path path(double ax, double ay, double az, double bx, double by, double bz);

        /** Whether a channel point cannot be here (inside a solid, non-conducting block). */
        boolean solid(double x, double y, double z);

        /**
         * Mean breakdown factor of the air between two points right now (hot plumes, ionisation —
         * see {@link AirField}); 1 = ordinary air. Earth paths are cached for seconds, so their air is
         * re-read here every solve.
         */
        default double airScale(double ax, double ay, double az, double bx, double by, double bz) { return 1; }

        /** Lowest {@link #airScale} anywhere right now: widens the breakdown search to match. */
        default double minAirScale() { return 1; }

        Probe AIR = new Probe() {
            @Override public ArcMedium.Path path(double ax, double ay, double az, double bx, double by, double bz) {
                return ArcMedium.Path.air(Math.sqrt(sq(ax - bx) + sq(ay - by) + sq(az - bz)));
            }
            @Override public boolean solid(double x, double y, double z) { return false; }
        };
    }

    /**
     * STRIKE: just broke down, regime not known yet. ARC: burning. CONTACT: welded touch. PULSED: a
     * spark train — the gap fires, dumps the capacitance behind it and quenches, again and again.
     */
    public enum Kind { STRIKE, ARC, CONTACT, PULSED }

    /** Windows a spark gap may stay dark (the supply recharging) before it is forgotten. */
    public static final int MAX_IDLE = 12;

    /** A discharge channel carried between solves. */
    public static final class Arc {
        public final int id;
        public Kind kind = Kind.STRIKE;
        /** Circuit attachment keys ({@link #EARTH} for the earth end). */
        public long keyA, keyB;
        /** Exposed point ids of the roots (−1: fixed root that never slides). */
        public long rootA = -1, rootB = -1;
        public int nodeA, nodeB;
        public boolean toEarth;
        /** Channel polyline, {@code path[0]} at root A. */
        public double[][] path;
        double[][] vel;
        /** Signed current A→B at the crest of the window (set by the owner before {@link #step}). */
        public double flow;
        /** Last solved RMS current, its damped estimate (for the secant resistance), peak voltage across. */
        public double amps, ampsEst = 1.0, volts;
        public double lengthM, pathOhms, earthOhms;
        /** Solves burnt; bumped generation = the channel jumped (restrike) and must not be interpolated. */
        public int age, generation;
        /** Cold breakdown voltage of the gap, V. */
        public double breakdownV;
        /**
         * Measured in the last solve (spark-gap element): breakdowns per second, mean energy of one
         * pulse (J), peak current (A), channel power (W, −1 = not measured), polarity of the voltage
         * across the gap (mean / RMS: ±1 DC, 0 AC) and the grid's drive frequency (Hz, 0 = DC).
         */
        public double rateHz, pulseJ, peakAmps, measuredW = -1, polarity, driveHz;
        int idle;

        Arc(int id) { this.id = id; }

        /** Circuit resistance: Ayrton secant at the estimated current plus what the path crosses. */
        public double ohms() {
            if (kind == Kind.CONTACT) return CONTACT_OHMS;
            double i = Math.max(ampsEst, 1e-3);
            return ArcPhysics.arcVoltage(lengthM, i) / i + pathOhms + earthOhms;
        }

        /** Power released in the channel itself (W). */
        public double powerW() {
            if (kind == Kind.CONTACT) return amps * amps * CONTACT_OHMS;
            if (measuredW >= 0) return measuredW;
            return amps * ArcPhysics.arcVoltage(lengthM, Math.max(amps, 1e-3));
        }

        /** What a burning channel holds across itself at the crest: all that any gap beside it can see. */
        double crestVolts() { return measuredW < 0 || amps <= 0 ? volts : Math.min(volts, 1.5 * measuredW / amps + amps * (pathOhms + earthOhms)); }

        /** Power delivered into each electrode root by the cathode/anode falls (W). */
        public double rootWatts() { return kind == Kind.ARC ? 0.5 * (ArcPhysics.AYRTON_A * amps + ArcPhysics.AYRTON_C) : 0; }

        /** The time-domain element of this channel for the next solve (null: a plain resistor). */
        public Component.SparkGap gap() {
            if (kind == Kind.CONTACT || breakdownV <= 0) return null;
            return ArcPhysics.gap(breakdownV, lengthM, pathOhms + earthOhms, kind == Kind.ARC ? Math.max(ampsEst, ArcPhysics.ARC_MIN_CURRENT) : 0);
        }
    }

    /** A circuit link for the next solve: a resistor, or the spark-gap element {@code gap} if non-null. */
    public record Link(long keyA, long keyB, double ohms, int arcId, Component.SparkGap gap) {
        public Link(long keyA, long keyB, double ohms, int arcId) { this(keyA, keyB, ohms, arcId, null); }
    }

    /**
     * Index layout of a measured current record handed to {@link #step}: {RMS, peak} for a plain
     * resistor link, followed by the gap's firing record when the link was a spark gap.
     */
    public static final int M_RMS = 0, M_PEAK = 1, M_FIRES = 2, M_ON = 3, M_ENERGY = 4, M_MAX_PULSE = 5,
            M_ON_END = 6, M_POLARITY = 7, M_SECONDS = 8, M_LEN = 9;

    /** Magnetic field (T) that acts on the channels: of the wires feeding them and of coils near them. */
    public interface Field { double[] at(double x, double y, double z); }

    public Field field;

    /** Grid drive frequency for the next {@link #step} (Hz, 0 = DC); tags the discharges for the visuals. */
    public double driveHz;

    /** A breakdown event: the streamer path, the voltage it broke at and whether it went to earth. */
    public record Spark(double[][] path, double volts, boolean toEarth, int arcId) {}

    /** Corona glow on a bare conductor below breakdown; {@code strength} = V / onset. */
    public record Corona(double x, double y, double z, double strength) {}

    public record Result(List<Arc> arcs, List<Arc> started, List<Arc> ended, List<Spark> sparks,
                         List<Corona> corona) {}

    public static final long EARTH = Long.MIN_VALUE;
    public static final double CONTACT_OHMS = 2e-3;
    public static final int MAX_ARCS = 16;
    public static final double MAX_GAP_M = 4.0;
    public static final double MAX_LENGTH_M = 16.0;
    /** Channel polyline resolution. */
    public static final int POINTS = 24;
    /** How far a root may hop along its conductor in one sub-step, m. */
    public static final double ROOT_HOP_M = 0.09;
    private static final int SUBSTEPS = 20;
    private static final int PROBES_PER_PAIR = 6;
    private static final int MAX_CORONA = 96;

    private final Map<Integer, Arc> arcs = new LinkedHashMap<>();
    private int nextId = 1;

    public Collection<Arc> arcs() { return arcs.values(); }

    public boolean isEmpty() { return arcs.isEmpty(); }

    /** The resistors the burning discharges add to the next solve. */
    public List<Link> links() {
        List<Link> out = new ArrayList<>(arcs.size());
        for (Arc a : arcs.values()) out.add(new Link(a.keyA, a.keyB, a.ohms(), a.id, a.gap()));
        return out;
    }

    /** Keep only discharges whose attachment keys still exist (after a rebuild). */
    public void retain(Set<Long> liveKeys) {
        arcs.values().removeIf(a -> !liveKeys.contains(a.keyA) || (a.keyB != EARTH && !liveKeys.contains(a.keyB)));
    }

    /**
     * Draw an arc where a current-carrying conductor just parted (a wire melting through, a fuse): it
     * starts a few millimetres long between the two separating ends and burns back until the source
     * can no longer hold it.
     */
    public Arc drawArc(long keyA, long keyB, double[] from, double[] to, double amps) {
        if (arcs.size() >= MAX_ARCS) return null;
        Arc a = new Arc(nextId++);
        a.kind = Kind.ARC;
        a.keyA = keyA;
        a.keyB = keyB;
        a.path = straight(from, to);
        a.vel = new double[POINTS][3];
        a.ampsEst = Math.max(ArcPhysics.ARC_MIN_CURRENT, amps);
        a.lengthM = length(a.path);
        a.breakdownV = ArcPhysics.paschenMinimum();
        arcs.put(a.id, a);
        return a;
    }

    /**
     * One solve's worth of discharge physics.
     *
     * @param cells    every exposed point of the grid, with its solved node
     * @param nodeOf   circuit node of an attachment key (−1 if gone)
     * @param currents arc id → {RMS, peak} current of the window just solved
     * @param dt       real seconds the window covered
     */
    public Result step(List<Exposed> cells, LongToIntFunction nodeOf, Voltages v, Map<Integer, double[]> currents,
                       Air air, Probe probe, double dt, Random rnd) {
        List<Arc> started = new ArrayList<>(), ended = new ArrayList<>();
        List<Spark> sparks = new ArrayList<>();
        List<Corona> corona = new ArrayList<>();

        Map<Long, Exposed> byId = new HashMap<>(cells.size() * 2);
        Map<Integer, List<Exposed>> byNode = new HashMap<>();
        Map<Long, List<Exposed>> byBody = new HashMap<>();
        for (Exposed e : cells) {
            byId.put(e.id(), e);
            byNode.computeIfAbsent(e.node(), k -> new ArrayList<>()).add(e);
            byBody.computeIfAbsent(e.body(), k -> new ArrayList<>()).add(e);
        }

        // ---- 1. burning discharges read their solved current ----
        var it = arcs.values().iterator();
        while (it.hasNext()) {
            Arc a = it.next();
            a.nodeA = nodeOf.applyAsInt(a.keyA);
            a.nodeB = a.keyB == EARTH ? 0 : nodeOf.applyAsInt(a.keyB);
            if (a.nodeA < 0 || a.nodeB < 0 || a.nodeA == a.nodeB || a.kind == Kind.CONTACT) {
                // Contacts are re-validated by the geometry pass below; the rest lost a terminal.
                if (a.kind != Kind.CONTACT || a.nodeA < 0 || a.nodeB < 0) { ended.add(a); it.remove(); }
                continue;
            }
            double[] c = currents.get(a.id);
            double rms = c == null ? 0 : c[0], peak = c == null ? 0 : c[1];
            a.amps = rms;
            a.volts = v.peak(a.nodeA, a.nodeB);
            a.driveHz = driveHz;
            if (c != null && c.length >= M_LEN) {
                if (!gapStep(a, c)) { ended.add(a); it.remove(); continue; }
                if (a.kind == Kind.ARC) evolve(a, byId, byBody, probe, dt, rnd);
                continue;
            }
            boolean sustained = rms >= ArcPhysics.ARC_MIN_CURRENT && peak <= ArcPhysics.SPARK_CREST * rms;
            if (!sustained || a.lengthM > MAX_LENGTH_M) {
                ended.add(a);
                it.remove();
                continue;
            }
            a.kind = Kind.ARC;
            a.age++;
            a.ampsEst = Math.sqrt(Math.max(a.ampsEst, 1e-3) * rms);
            evolve(a, byId, byBody, probe, dt, rnd);
        }

        // ---- 2. gaps: strike, restrike, contact ----
        double maxV = 0;
        Map<Integer, Double> toEarth = new HashMap<>();
        // No pair can have more across it than its two highest voltages to earth together. Comparing the
        // recorded curves of every pair would cost the square of the network's size.
        int hot = 0, second = 0;
        double hotV = 0, secondV = 0;
        for (int n : byNode.keySet()) {
            double e = toEarth.computeIfAbsent(n, q -> v.peak(q, 0));
            if (e > hotV) { second = hot; secondV = hotV; hot = n; hotV = e; }
            else if (e > secondV) { second = n; secondV = e; }
        }
        maxV = hotV + secondV;
        double minScale = Math.max(0.05, Math.min(1, probe.minAirScale()));
        double reach = Math.min(MAX_GAP_M, maxGapFor(maxV * 1.05 / minScale, air));
        Set<Long> contactPairs = new HashSet<>();
        if (cells.size() > 1) searchPairs(cells, v, air, probe, reach, minScale, started, sparks, contactPairs);
        // Contacts that no longer touch fall apart.
        var ci = arcs.values().iterator();
        while (ci.hasNext()) {
            Arc a = ci.next();
            if (a.kind == Kind.CONTACT && !contactPairs.contains(nodePair(a.nodeA, a.nodeB))) { ended.add(a); ci.remove(); }
        }
        searchEarth(cells, byNode, v, air, probe, started, sparks);

        // ---- 3. corona on live bare conductors below breakdown ----
        Set<Long> roots = new HashSet<>();
        for (Arc a : arcs.values()) { roots.add(a.rootA); roots.add(a.rootB); }
        double delta = ArcPhysics.airDensity(air.pressurePa(), air.tempC());
        int stride = Math.max(1, cells.size() / (MAX_CORONA * 2));
        Map<Integer, Double> nodeStress = new HashMap<>();
        final int hot1 = hot, hot2 = second;
        for (int i = 0; maxV >= 2000 && i < cells.size() && corona.size() < MAX_CORONA; i += stride) {
            Exposed e = cells.get(i);
            if (roots.contains(e.id())) continue;
            double vr = nodeStress.computeIfAbsent(e.node(), node -> {
                double m = v.peak(node, 0);
                return Math.max(m, Math.max(v.peak(node, hot1), v.peak(node, hot2)));
            });
            if (vr < 2000) continue;
            double ret = e.earth() != null ? Math.max(0.05, e.earth().path().airM()) : 1.0;
            double onset = ArcPhysics.coronaOnset(ArcPhysics.ELECTRODE_RADIUS, ret, delta);
            if (vr > onset) corona.add(new Corona(e.x(), e.y(), e.z(), vr / onset));
        }
        return new Result(new ArrayList<>(arcs.values()), started, ended, sparks, corona);
    }

    /**
     * Classify a channel from its spark-gap record: burning most of the window on a sustaining
     * current is an arc; firing and quenching is a spark train; a dark gap waits a few windows for
     * the supply to recharge. Returns false when the discharge is over.
     */
    private static boolean gapStep(Arc a, double[] c) {
        double secs = Math.max(1e-6, c[M_SECONDS]);
        int fires = (int) c[M_FIRES];
        double rms = c[M_RMS];
        a.peakAmps = c[M_PEAK];
        a.measuredW = c[M_ENERGY] / secs;
        a.polarity = Math.max(-1, Math.min(1, c[M_POLARITY]));
        a.rateHz = fires / secs;
        if (a.lengthM > MAX_LENGTH_M) return false;
        boolean burning = rms >= ArcPhysics.ARC_MIN_CURRENT && c[M_ON] > 0.5;
        if (burning) {
            a.kind = Kind.ARC;
            a.age++;
            a.idle = 0;
            a.pulseJ = 0;
            a.ampsEst = Math.sqrt(Math.max(a.ampsEst, 1e-3) * rms);
            return true;
        }
        if (a.kind == Kind.ARC && fires == 0) return false; // the arc went out
        if (fires > 0) {
            if (a.kind == Kind.ARC) {
                // A burning arc collapsed into a spark train: the next pulses take a fresh, straight path.
                a.path = straight(a.path[0], a.path[a.path.length - 1]);
                a.vel = new double[POINTS][3];
                a.lengthM = Math.max(1e-4, length(a.path) - (a.toEarth ? 1 : 2) * ArcPhysics.ELECTRODE_RADIUS);
                a.generation++;
            }
            a.kind = Kind.PULSED;
            a.pulseJ = c[M_ENERGY] / fires;
            a.ampsEst = ArcPhysics.ARC_MIN_CURRENT;
            a.idle = 0;
            a.age++;
            return true;
        }
        a.pulseJ = 0;
        return ++a.idle <= MAX_IDLE && a.volts >= 0.4 * a.breakdownV;
    }

    // ------------------------------------------------------------------ breakdown search

    private record Candidate(Exposed a, Exposed b, double airRatio, double gap) {}

    private void searchPairs(List<Exposed> cells, Voltages v, Air air, Probe probe, double reach, double minScale,
                             List<Arc> started, List<Spark> sparks, Set<Long> contactPairs) {
        double cell = Math.max(0.1, reach);
        Map<Long, List<Exposed>> grid = new HashMap<>();
        int number = 0;
        List<Exposed> numbered = new ArrayList<>(cells.size());
        for (Exposed e : cells) numbered.add(e.withIndex(number++));
        cells = numbered;
        for (Exposed e : cells) grid.computeIfAbsent(bucket(e.x(), e.y(), e.z(), cell), k -> new ArrayList<>()).add(e);
        Map<Long, List<Candidate>> byPair = new HashMap<>();
        // Of all gaps from one point to another conductor only the shortest can break down first.
        Map<Long, Candidate> nearest = new HashMap<>();
        Map<Long, Candidate> touching = new HashMap<>();
        // One solved voltage per node pair: thousands of point pairs share a handful of node pairs.
        Map<Long, Double> pairVolts = new HashMap<>();
        double touch = 2 * ArcPhysics.ELECTRODE_RADIUS;
        for (Exposed e : cells) {
            int bx = (int) Math.floor(e.x() / cell), by = (int) Math.floor(e.y() / cell), bz = (int) Math.floor(e.z() / cell);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                List<Exposed> l = grid.get(key(bx + dx, by + dy, bz + dz));
                if (l == null) continue;
                for (Exposed o : l) {
                    if (o.node() == e.node() || o.id() <= e.id()) continue;
                    double dist = Math.sqrt(sq(o.x() - e.x()) + sq(o.y() - e.y()) + sq(o.z() - e.z()));
                    double gap = dist - touch;
                    if (gap > reach) continue;
                    long pk = nodePair(e.node(), o.node());
                    if (gap <= 0) {
                        if (o.body() == e.body()) continue; // neighbouring points of one short piece
                        Candidate prev = touching.get(pk);
                        if (prev == null || gap < prev.gap()) touching.put(pk, new Candidate(e, o, 1e9, gap));
                        continue;
                    }
                    double dv = pairVolts.computeIfAbsent(pk, q -> v.peak(e.node(), o.node()));
                    if (dv < 300) continue;
                    long side = ((long) e.index() << 32) | o.node();
                    Candidate prev = nearest.get(side);
                    if (prev == null || gap < prev.gap()) nearest.put(side, new Candidate(e, o, 0, gap));
                }
            }
        }
        // The air differs from place to place: a flame or a hot plume may open a wider gap before the
        // narrowest one, so every gap is weighed with the air it really has.
        for (Candidate c : nearest.values()) {
            long pk = nodePair(c.a().node(), c.b().node());
            double vb = ArcPhysics.rodGapBreakdown(c.gap(), ArcPhysics.ELECTRODE_RADIUS, air.pressurePa(), air.tempC(), air.absHumidity());
            double ratio = pairVolts.get(pk) / vb;
            if (ratio < 0.6 * minScale) continue;
            if (minScale < 0.999) {
                ratio /= Math.max(0.05, probe.airScale(c.a().x(), c.a().y(), c.a().z(), c.b().x(), c.b().y(), c.b().z()));
            }
            byPair.computeIfAbsent(pk, k -> new ArrayList<>()).add(new Candidate(c.a(), c.b(), ratio, c.gap()));
        }
        // Touching conductors: weld them with a contact.
        for (Map.Entry<Long, Candidate> t : touching.entrySet()) {
            contactPairs.add(t.getKey());
            Arc existing = arcBetween(t.getValue().a().node(), t.getValue().b().node());
            if (existing != null) {
                if (existing.kind != Kind.CONTACT) {
                    existing.kind = Kind.CONTACT;
                    existing.generation++;
                }
                continue;
            }
            if (arcs.size() >= MAX_ARCS) break;
            Arc a = newArc(t.getValue().a(), t.getValue().b());
            a.kind = Kind.CONTACT;
            a.breakdownV = 0;
            started.add(a);
        }
        // Breakdown: per node pair, probe the most promising gaps through the real world.
        for (Map.Entry<Long, List<Candidate>> en : byPair.entrySet()) {
            if (touching.containsKey(en.getKey())) continue;
            List<Candidate> cs = en.getValue();
            cs.sort(Comparator.comparingDouble(Candidate::airRatio).reversed());
            Candidate best = null;
            ArcMedium.Path bestPath = null;
            double bestRatio = 0, bestVb = Double.POSITIVE_INFINITY;
            for (int k = 0; k < Math.min(PROBES_PER_PAIR, cs.size()); k++) {
                Candidate c = cs.get(k);
                ArcMedium.Path p = probe.path(c.a().x(), c.a().y(), c.a().z(), c.b().x(), c.b().y(), c.b().z());
                // The probe measures centre to centre; the electrodes' own radii are not air.
                ArcMedium.Path adj = new ArcMedium.Path(Math.max(1e-5, Math.min(p.airM(), c.gap())), p.dielectricV(),
                        p.ohms(), p.blocked(), p.flammable(), p.airScale());
                double vb = ArcMedium.breakdown(adj, air);
                double ratio = pairVolts.get(en.getKey()) / vb;
                if (ratio > bestRatio || (ratio == bestRatio && vb < bestVb)) {
                    bestRatio = ratio; best = c; bestPath = adj; bestVb = vb;
                }
            }
            if (best == null) continue;
            Arc existing = arcBetween(best.a().node(), best.b().node());
            if (existing != null) {
                // Restrike: the voltage across a stretched arc has climbed above the breakdown of a
                // much shorter gap — the old channel dies, a new one jumps the short gap.
                if (existing.kind == Kind.ARC && existing.crestVolts() > bestVb
                        && existing.lengthM > 1.35 * best.gap() + 0.02
                        && !(existing.rootA == best.a().id() && existing.rootB == best.b().id())
                        && !(existing.rootA == best.b().id() && existing.rootB == best.a().id())) {
                    restrike(existing, best.a(), best.b(), bestPath);
                    existing.breakdownV = bestVb;
                    started.add(existing);
                    sparks.add(new Spark(copy(existing.path), existing.volts, false, existing.id));
                }
                continue;
            }
            if (bestRatio <= 1.0 || arcs.size() >= MAX_ARCS) continue;
            Arc a = newArc(best.a(), best.b());
            a.pathOhms = bestPath.ohms();
            a.breakdownV = bestVb;
            a.driveHz = driveHz;
            a.volts = v.peak(best.a().node(), best.b().node());
            started.add(a);
            sparks.add(new Spark(copy(a.path), a.volts, false, a.id));
        }
    }

    /** An earth path with the air between the point and its earth re-read from the probe. */
    private static ArcMedium.Path earthPath(Exposed e, Probe probe) {
        Earth earth = e.earth();
        double s = probe.airScale(e.x(), e.y(), e.z(), earth.x(), earth.y(), earth.z());
        return s >= 0.999 ? earth.path() : earth.path().withAirScale(s * earth.path().airScale());
    }

    private void searchEarth(List<Exposed> cells, Map<Integer, List<Exposed>> byNode, Voltages v, Air air,
                             Probe probe, List<Arc> started, List<Spark> sparks) {
        for (Map.Entry<Integer, List<Exposed>> en : byNode.entrySet()) {
            int node = en.getKey();
            if (node <= 0 || arcs.size() >= MAX_ARCS) continue;
            double dv = v.peak(node, 0);
            if (dv < 300) continue;
            Exposed best = null;
            double bestRatio = 1.0;
            for (Exposed e : en.getValue()) {
                Earth earth = e.earth();
                if (earth == null || earth.path().airM() <= 1e-4) continue; // touching earth: it leaks, no arc
                double ratio = dv / ArcMedium.breakdown(earthPath(e, probe), air);
                if (ratio > bestRatio) { bestRatio = ratio; best = e; }
            }
            Arc existing = null;
            for (Arc a : arcs.values()) if (a.toEarth && a.nodeA == node) { existing = a; break; }
            if (best == null) continue;
            Earth earth = best.earth();
            ArcMedium.Path bestPath = earthPath(best, probe);
            if (existing != null) {
                double vbBest = ArcMedium.breakdown(bestPath, air);
                if (existing.kind == Kind.ARC && existing.volts > vbBest
                        && existing.lengthM > 1.35 * earth.path().airM() + 0.02 && existing.rootA != best.id()) {
                    existing.rootA = best.id();
                    existing.keyA = best.conductor();
                    existing.path = straight(new double[]{best.x(), best.y(), best.z()}, new double[]{earth.x(), earth.y(), earth.z()});
                    existing.vel = new double[POINTS][3];
                    existing.lengthM = length(existing.path);
                    existing.earthOhms = earth.ohms();
                    existing.pathOhms = earth.path().ohms();
                    existing.breakdownV = vbBest;
                    existing.generation++;
                    started.add(existing);
                    sparks.add(new Spark(copy(existing.path), existing.volts, true, existing.id));
                }
                continue;
            }
            Arc a = new Arc(nextId++);
            a.toEarth = true;
            a.keyA = best.conductor();
            a.keyB = EARTH;
            a.rootA = best.id();
            a.nodeA = node;
            a.path = straight(new double[]{best.x(), best.y(), best.z()}, new double[]{earth.x(), earth.y(), earth.z()});
            a.vel = new double[POINTS][3];
            a.lengthM = length(a.path);
            a.earthOhms = earth.ohms();
            a.pathOhms = earth.path().ohms();
            a.breakdownV = ArcMedium.breakdown(bestPath, air);
            a.driveHz = driveHz;
            a.volts = dv;
            arcs.put(a.id, a);
            started.add(a);
            sparks.add(new Spark(copy(a.path), dv, true, a.id));
        }
    }

    private Arc newArc(Exposed e, Exposed o) {
        Arc a = new Arc(nextId++);
        a.keyA = e.conductor();
        a.keyB = o.conductor();
        a.rootA = e.id();
        a.rootB = o.id();
        a.nodeA = e.node();
        a.nodeB = o.node();
        a.path = straight(new double[]{e.x(), e.y(), e.z()}, new double[]{o.x(), o.y(), o.z()});
        a.vel = new double[POINTS][3];
        a.lengthM = Math.max(1e-4, length(a.path) - 2 * ArcPhysics.ELECTRODE_RADIUS);
        arcs.put(a.id, a);
        return a;
    }

    private void restrike(Arc a, Exposed e, Exposed o, ArcMedium.Path p) {
        a.rootA = e.id();
        a.rootB = o.id();
        a.keyA = e.conductor();
        a.keyB = o.conductor();
        a.path = straight(new double[]{e.x(), e.y(), e.z()}, new double[]{o.x(), o.y(), o.z()});
        a.vel = new double[POINTS][3];
        a.lengthM = Math.max(1e-4, length(a.path) - 2 * ArcPhysics.ELECTRODE_RADIUS);
        a.pathOhms = p.ohms();
        a.age = 0;
        a.generation++;
    }

    private Arc arcBetween(int n1, int n2) {
        for (Arc a : arcs.values()) {
            if (a.toEarth) continue;
            if ((a.nodeA == n1 && a.nodeB == n2) || (a.nodeA == n2 && a.nodeB == n1)) return a;
        }
        return null;
    }

    // ------------------------------------------------------------------ channel dynamics

    /**
     * Move a burning channel through one window: buoyant rise, correlated turbulence, tension, solid
     * blocks in the way, roots sliding along their conductors, then even re-spacing.
     */
    private void evolve(Arc a, Map<Long, Exposed> byId, Map<Long, List<Exposed>> byBody,
                               Probe probe, double dt, Random rnd) {
        double[][] p = a.path;
        int n = p.length;
        double h = dt / SUBSTEPS;
        double perMetre = a.powerW() / Math.max(0.01, a.lengthM);
        double rise = ArcPhysics.riseSpeed(perMetre);
        double[][] push = new double[n][3];
        for (int s = 0; s < SUBSTEPS; s++) {
            if (s % 5 == 0) magneticDrift(a, push);
            // Eddies of the hot plume bend the channel in long waves (its first modes), each wandering
            // smoothly; a short channel is stiff.
            double eddy = 0.9 * Math.min(1, a.lengthM / 0.25) * Math.sqrt(h);
            for (int m = 1; m <= MODES; m++) for (int c = 0; c < 3; c++) {
                double[] v = a.vel[m];
                v[c] = v[c] * Math.exp(-h / 0.12) + rnd.nextGaussian() * eddy / m * (c == 1 ? 0.5 : 1);
            }
            for (int i = 1; i < n - 1; i++) {
                double t = i / (double) (n - 1);
                double[] d = {push[i][0], rise + push[i][1], push[i][2]};
                for (int m = 1; m <= MODES; m++) {
                    double w = Math.sin(Math.PI * m * t);
                    for (int c = 0; c < 3; c++) d[c] += a.vel[m][c] * w;
                }
                double nx = p[i][0] + d[0] * h, ny = p[i][1] + d[1] * h, nz = p[i][2] + d[2] * h;
                if (!probe.solid(nx, ny, nz)) { p[i][0] = nx; p[i][1] = ny; p[i][2] = nz; }
                else if (!probe.solid(nx, p[i][1], nz)) { p[i][0] = nx; p[i][2] = nz; } // slides along a ceiling
            }
            // Tension: the hot column's pinch smooths out bends, sideways more than along the rise.
            double[] prev = p[0].clone();
            for (int i = 1; i < n - 1; i++) {
                double[] own = p[i].clone();
                p[i][0] += 0.3 * (prev[0] + p[i + 1][0] - 2 * own[0]);
                p[i][1] += 0.1 * (prev[1] + p[i + 1][1] - 2 * own[1]);
                p[i][2] += 0.3 * (prev[2] + p[i + 1][2] - 2 * own[2]);
                prev = own;
            }
            slideRoot(a, true, byId, byBody, rise, push, h);
            if (!a.toEarth) slideRoot(a, false, byId, byBody, rise, push, h);
            resample(p);
        }
        a.lengthM = Math.max(1e-4, length(p) - (a.toEarth ? 1 : 2) * ArcPhysics.ELECTRODE_RADIUS);
    }

    private static final int MODES = 4;

    /**
     * Speed at which the Lorentz force drives the channel sideways through the air: force per metre
     * I × B against the drag of a cylinder. B is that of the feeding wires, of coils nearby and of the
     * rest of the channel itself; so rails throw an arc outwards and a magnet blows it out.
     */
    private void magneticDrift(Arc a, double[][] out) {
        double[][] p = a.path;
        int n = p.length;
        double thick = 0.004 * Math.max(1, Math.pow(Math.abs(a.flow) / 5, 0.35));
        for (int i = 0; i < n; i++) {
            out[i][0] = out[i][1] = out[i][2] = 0;
            if (field == null || Math.abs(a.flow) < 0.005) continue;
            double[] b = field.at(p[i][0], p[i][1], p[i][2]);
            for (int j = 1; j < n; j++) {
                if (Math.abs(j - i) < 2 || Math.abs(j - 1 - i) < 2) continue;
                double lx = p[j][0] - p[j - 1][0], ly = p[j][1] - p[j - 1][1], lz = p[j][2] - p[j - 1][2];
                double rx = p[i][0] - (p[j][0] + p[j - 1][0]) / 2, ry = p[i][1] - (p[j][1] + p[j - 1][1]) / 2,
                        rz = p[i][2] - (p[j][2] + p[j - 1][2]) / 2;
                double r2 = rx * rx + ry * ry + rz * rz + 2.5e-5;
                double k = 1e-7 * a.flow / (r2 * Math.sqrt(r2)) * (driveHz > 0 ? 0.5 : 1);
                b[0] += k * (ly * rz - lz * ry);
                b[1] += k * (lz * rx - lx * rz);
                b[2] += k * (lx * ry - ly * rx);
            }
            double[] u = p[Math.max(0, i - 1)], w = p[Math.min(n - 1, i + 1)];
            double l = Math.max(1e-6, dist(u, w));
            double tx = (w[0] - u[0]) / l, ty = (w[1] - u[1]) / l, tz = (w[2] - u[2]) / l;
            double fx = a.flow * (ty * b[2] - tz * b[1]), fy = a.flow * (tz * b[0] - tx * b[2]), fz = a.flow * (tx * b[1] - ty * b[0]);
            double f = Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (f < 1e-9) continue;
            double speed = Math.min(25, Math.sqrt(2 * f / (1.2 * 1.1 * thick)));
            out[i][0] = fx / f * speed;
            out[i][1] = fy / f * speed;
            out[i][2] = fz / f * speed;
        }
    }

    /**
     * Move a root along its conductor. The electrode spot follows the foot of the hot column without
     * jumps: along the metal, as far as the column pulls it and no faster than the column itself moves.
     */
    private static void slideRoot(Arc a, boolean first, Map<Long, Exposed> byId, Map<Long, List<Exposed>> byBody,
                                  double rise, double[][] push, double h) {
        long rootId = first ? a.rootA : a.rootB;
        Exposed root = rootId < 0 ? null : byId.get(rootId);
        if (root == null) return;
        double[][] p = a.path;
        int n = p.length;
        double[] r = first ? p[0] : p[n - 1], near = first ? p[1] : p[n - 2], next = first ? p[2] : p[n - 3];
        double[] m = push[first ? 1 : n - 2];
        double px = 0.5 * (near[0] + next[0]) - r[0] + m[0] * h, py = 0.5 * (near[1] + next[1]) - r[1] + (rise + m[1]) * h,
                pz = 0.5 * (near[2] + next[2]) - r[2] + m[2] * h;
        double limit = (1.4 * rise + Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2])) * h;
        double best = 1e-5;
        double[] to = null;
        for (Exposed c : byBody.getOrDefault(root.body(), List.of())) {
            double dx = c.x() - r[0], dy = c.y() - r[1], dz = c.z() - r[2];
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-6 || d > ROOT_HOP_M) continue;
            double pull = (px * dx + py * dy + pz * dz) / d;
            // Neighbours in the same direction pull alike; the nearer one keeps the spot on a bent wire.
            double score = pull * (1 - 0.2 * d / ROOT_HOP_M);
            if (score <= best) continue;
            best = score;
            double go = Math.min(Math.min(pull, limit), d) / d;
            to = new double[]{r[0] + dx * go, r[1] + dy * go, r[2] + dz * go};
        }
        if (to == null) return;
        r[0] = to[0]; r[1] = to[1]; r[2] = to[2];
        Exposed at = root;
        double nd = dist(root.x(), root.y(), root.z(), r);
        for (Exposed c : byBody.get(root.body())) {
            double d = dist(c.x(), c.y(), c.z(), r);
            if (d < nd - 1e-9) { nd = d; at = c; }
        }
        if (first) { a.rootA = at.id(); a.keyA = at.conductor(); }
        else { a.rootB = at.id(); a.keyB = at.conductor(); }
    }

    /** Re-space the polyline's points evenly along its length (ends fixed). */
    static void resample(double[][] p) {
        int n = p.length;
        double[] cum = new double[n];
        for (int i = 1; i < n; i++) cum[i] = cum[i - 1] + dist(p[i - 1], p[i]);
        double total = cum[n - 1];
        if (total < 1e-9) return;
        double[][] q = new double[n][];
        q[0] = p[0].clone();
        q[n - 1] = p[n - 1].clone();
        int j = 1;
        for (int i = 1; i < n - 1; i++) {
            double target = total * i / (n - 1);
            while (j < n - 1 && cum[j] < target) j++;
            double seg = cum[j] - cum[j - 1];
            double t = seg < 1e-12 ? 0 : (target - cum[j - 1]) / seg;
            q[i] = new double[]{p[j - 1][0] + (p[j][0] - p[j - 1][0]) * t, p[j - 1][1] + (p[j][1] - p[j - 1][1]) * t,
                    p[j - 1][2] + (p[j][2] - p[j - 1][2]) * t};
        }
        for (int i = 0; i < n; i++) p[i] = q[i];
    }

    // ------------------------------------------------------------------ helpers

    /** Largest gap that {@code volts} can break down in air (bisection on the rod-gap curve). */
    public static double maxGapFor(double volts, Air air) {
        double lo = 1e-5, hi = MAX_GAP_M;
        if (ArcPhysics.rodGapBreakdown(hi, ArcPhysics.ELECTRODE_RADIUS, air.pressurePa(), air.tempC(), air.absHumidity()) < volts) return hi;
        for (int i = 0; i < 40; i++) {
            double mid = Math.sqrt(lo * hi);
            if (ArcPhysics.rodGapBreakdown(mid, ArcPhysics.ELECTRODE_RADIUS, air.pressurePa(), air.tempC(), air.absHumidity()) < volts) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    static double[][] straight(double[] a, double[] b) {
        double[][] p = new double[POINTS][];
        for (int i = 0; i < POINTS; i++) {
            double t = i / (double) (POINTS - 1);
            p[i] = new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
        }
        return p;
    }

    public static double length(double[][] p) {
        double l = 0;
        for (int i = 1; i < p.length; i++) l += dist(p[i - 1], p[i]);
        return l;
    }

    static double[][] copy(double[][] p) {
        double[][] q = new double[p.length][];
        for (int i = 0; i < p.length; i++) q[i] = p[i].clone();
        return q;
    }

    private static long nodePair(int a, int b) {
        return a < b ? ((long) a << 32) | (b & 0xFFFFFFFFL) : ((long) b << 32) | (a & 0xFFFFFFFFL);
    }

    private static double dist(double[] a, double[] b) { return Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2])); }

    private static double dist(double x, double y, double z, double[] b) { return Math.sqrt(sq(x - b[0]) + sq(y - b[1]) + sq(z - b[2])); }

    private static double sq(double v) { return v * v; }

    private static long bucket(double x, double y, double z, double cell) {
        return key((int) Math.floor(x / cell), (int) Math.floor(y / cell), (int) Math.floor(z / cell));
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }
}

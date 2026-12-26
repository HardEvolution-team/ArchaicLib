package com.electrifiedded.archaiclib.haev.api.ree.arc;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

/**
 * A small simulation of the air around electrical apparatus, on a sparse grid of
 * {@value #CELL_M} m cells (only cells something happened in exist). Pure — no Minecraft types.
 *
 * <p>Per cell it tracks three things that change how the air breaks down and what it does to people:
 * <ul>
 *   <li><b>Heat</b> (K above ambient). Hot gas is thin: the breakdown field scales with the relative
 *       density {@code δ = T_amb / T}, so a flame (≈1 800 K core, a few hundred K in its plume) cuts the
 *       hold-off of the air it fills several-fold. Heat rises (buoyant plume), mixes and cools.</li>
 *   <li><b>Ionisation</b> (free charge density, 1 = {@value #ION_UNIT} pairs/cm³ — a candle flame's
 *       plume). Seed electrons let avalanches start without waiting for a stray cosmic-ray electron
 *       and lower the streamer inception field. Ions ride the plume and recombine in seconds.</li>
 *   <li><b>Ozone</b> (ppm). Made by corona and sparks (O₂ split by electron impact), destroyed by heat
 *       (above ~250 °C it falls apart in milliseconds — an arc's own column makes NOx instead), decays
 *       in still air over minutes, spreads by diffusion and drift. 0.1 ppm smells, ~1 ppm hurts, tens of
 *       ppm for minutes are dangerous.</li>
 * </ul>
 */
public final class AirField {

    public static final double CELL_M = 0.5;
    /** Normalisation of the ionisation value, ion pairs per cm³. */
    public static final double ION_UNIT = 1e9;
    /** Heat capacity of one cell of air, J/K (ρ·c·V = 1.2·1005·0.125). */
    public static final double CELL_HEAT_J_PER_K = 1.2 * 1005 * CELL_M * CELL_M * CELL_M;
    /** Ozone e-folding time in still air, s (indoor surfaces scrub it within minutes). */
    public static final double OZONE_TAU_S = 240;
    /** Ion recombination time at plume densities, s. */
    public static final double ION_TAU_S = 1.5;
    /** Heat loss (mixing with the surroundings) time constant, s. */
    public static final double HEAT_TAU_S = 4;
    /** Above this excess temperature ozone is destroyed thermally. */
    public static final double OZONE_THERMAL_K = 230;
    /** Grams of ozone per joule of corona/spark energy (~ 50 g/kWh, a good ozoniser). */
    public static final double OZONE_G_PER_J = 50.0 / 3.6e6;
    /** ppm of a cell per gram of ozone in it (1 ppm of O3 in 1 m³ ≈ 2 mg). */
    public static final double PPM_PER_G = 1.0 / (2.0e-3 * CELL_M * CELL_M * CELL_M);

    private static final double MIN_HEAT = 0.05, MIN_IONS = 1e-3, MIN_OZONE = 1e-3;
    private static final int MAX_CELLS = 16384;

    /** One cell's state. */
    public static final class Cell {
        public double heatK, ions, ozonePpm;

        boolean negligible() { return heatK < MIN_HEAT && ions < MIN_IONS && ozonePpm < MIN_OZONE; }
    }

    private final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();

    public int size() { return cells.size(); }

    public boolean isEmpty() { return cells.isEmpty(); }

    public void clear() { cells.clear(); }

    // ------------------------------------------------------------------ sources

    /** Release {@code joules} of heat into the air at a point. */
    public void addHeat(double x, double y, double z, double joules) {
        if (joules > 0) cell(x, y, z).heatK += joules / CELL_HEAT_J_PER_K;
    }

    /** Raise the ionisation at a point by {@code amount} units (see {@link #ION_UNIT}). */
    public void addIons(double x, double y, double z, double amount) {
        if (amount > 0) cell(x, y, z).ions += amount;
    }

    /** Ozone produced by {@code joules} of corona / spark energy at a point. */
    public void addDischargeEnergy(double x, double y, double z, double joules) {
        if (joules <= 0) return;
        Cell c = cell(x, y, z);
        if (c.heatK < OZONE_THERMAL_K) c.ozonePpm += joules * OZONE_G_PER_J * PPM_PER_G;
        c.ions += Math.min(5, joules * 0.02);
    }

    /**
     * Something hot sits at a point (a flame, an arc column, lava): pins the local excess temperature
     * at least to {@code kelvin} and its ionisation to at least {@code ions}.
     */
    public void hold(double x, double y, double z, double kelvin, double ions) {
        Cell c = cell(x, y, z);
        c.heatK = Math.max(c.heatK, kelvin);
        c.ions = Math.max(c.ions, ions);
        minFactor = Math.min(minFactor, breakdownFactor(c.heatK, c.ions, 20));
    }

    // ------------------------------------------------------------------ queries

    public Cell at(double x, double y, double z) {
        return cells.get(key(x, y, z));
    }

    public double heatAt(double x, double y, double z) {
        Cell c = at(x, y, z);
        return c == null ? 0 : c.heatK;
    }

    public double ionsAt(double x, double y, double z) {
        Cell c = at(x, y, z);
        return c == null ? 0 : c.ions;
    }

    public double ozoneAt(double x, double y, double z) {
        Cell c = at(x, y, z);
        return c == null ? 0 : c.ozonePpm;
    }

    /**
     * Factor (0..1] on the breakdown field of the air at a point, relative to ambient air at
     * {@code ambientC}: thinner hot gas ({@code δ = T_amb/T}) and seed ionisation (inception field
     * down to ~half in a strongly ionised plume).
     */
    public double breakdownFactor(double x, double y, double z, double ambientC) {
        Cell c = at(x, y, z);
        if (c == null) return 1;
        return breakdownFactor(c.heatK, c.ions, ambientC);
    }

    public static double breakdownFactor(double heatK, double ions, double ambientC) {
        double tAmb = ambientC + 273.15;
        double density = tAmb / (tAmb + Math.max(0, heatK));
        double ionised = 1 - 0.5 * ions / (ions + 1);
        return Math.max(0.05, density * ionised);
    }

    /**
     * Mean breakdown factor along a straight path (sampled every quarter cell) — what a discharge
     * between the two points actually has to cross.
     */
    public double pathFactor(double ax, double ay, double az, double bx, double by, double bz, double ambientC) {
        if (cells.isEmpty()) return 1;
        double len = Math.sqrt(sq(bx - ax) + sq(by - ay) + sq(bz - az));
        int n = Math.max(1, (int) Math.ceil(len / (CELL_M * 0.25)));
        double sum = 0;
        for (int i = 0; i < n; i++) {
            double t = (i + 0.5) / n;
            sum += breakdownFactor(ax + (bx - ax) * t, ay + (by - ay) * t, az + (bz - az) * t, ambientC);
        }
        return sum / n;
    }

    // ------------------------------------------------------------------ dynamics

    /**
     * Advance {@code dt} seconds: the hot plume rises (carrying its heat, ions and some ozone up a
     * cell at the plume's speed), everything mixes into the six neighbours, heat bleeds away, ions
     * recombine, ozone decays (and is destroyed outright where the air is hot).
     */
    public void step(double dt) {
        if (cells.isEmpty() || dt <= 0) return;
        double heatKeep = Math.exp(-dt / HEAT_TAU_S);
        double ionKeep = Math.exp(-dt / ION_TAU_S);
        double ozoneKeep = Math.exp(-dt / OZONE_TAU_S);
        // 1. Local change: cooling, recombination, decay (thermal destruction where it is hot NOW).
        for (Cell c : cells.values()) {
            double keep = c.heatK > OZONE_THERMAL_K ? Math.exp(-dt / 0.05) : ozoneKeep;
            c.ozonePpm *= keep;
            c.heatK *= heatKeep;
            c.ions *= ionKeep;
        }
        // 2. Transport, conservative: what leaves a cell arrives somewhere. A flux too small to be
        // worth a new cell stays home instead of vanishing.
        Long2ObjectOpenHashMap<Cell> delta = new Long2ObjectOpenHashMap<>();
        // Eddy diffusion to each neighbour per step (~0.02 m^2/s in still air).
        double diff = Math.min(0.12, 0.02 * dt / (CELL_M * CELL_M));
        int room = MAX_CELLS - cells.size();
        for (Long2ObjectMap.Entry<Cell> e : cells.long2ObjectEntrySet()) {
            long k = e.getLongKey();
            Cell c = e.getValue();
            // Plume rise: buoyant velocity ~ sqrt(g L dT / T), capped.
            double w = Math.min(2.0, Math.sqrt(9.81 * CELL_M * Math.max(0, c.heatK) / 300.0));
            double up = Math.min(0.7, w * dt / CELL_M);
            if (up > 1e-3) {
                // Part of the heat is mixed away on the way up; ozone is half entrained.
                room = move(delta, k, offset(k, 0, 1, 0), c.heatK * up, c.heatK * up * 0.85,
                        c.ions * up, c.ozonePpm * up * 0.5, room);
            }
            if (diff > 0) {
                for (int f = 0; f < 6; f++) {
                    room = move(delta, k, offset(k, DX[f], DY[f], DZ[f]), diff * c.heatK, diff * c.heatK,
                            diff * c.ions, diff * c.ozonePpm, room);
                }
            }
        }
        for (Long2ObjectMap.Entry<Cell> e : delta.long2ObjectEntrySet()) {
            Cell d = e.getValue();
            Cell c = cells.get(e.getLongKey());
            if (c == null) {
                c = new Cell();
                cells.put(e.getLongKey(), c);
            }
            c.heatK = Math.max(0, c.heatK + d.heatK);
            c.ions = Math.max(0, c.ions + d.ions);
            c.ozonePpm = Math.max(0, c.ozonePpm + d.ozonePpm);
        }
        cells.values().removeIf(Cell::negligible);
        minFactor = 1;
        for (Cell c : cells.values()) minFactor = Math.min(minFactor, breakdownFactor(c.heatK, c.ions, 20));
    }

    private double minFactor = 1;

    /** Lowest breakdown factor of any cell after the last step (or since a source was added). */
    public double minFactor() { return cells.isEmpty() ? 1 : minFactor; }

    /**
     * Move heat (leaving {@code heatOut}, arriving {@code heatIn}), ions and ozone from cell
     * {@code from} to {@code to}. Into a cell that does not exist yet only if the flux is worth it and
     * there is room; returns the room left.
     */
    private int move(Long2ObjectOpenHashMap<Cell> delta, long from, long to, double heatOut, double heatIn,
                     double ions, double ozone, int room) {
        boolean exists = cells.containsKey(to) || delta.containsKey(to);
        if (!exists) {
            if (heatIn < MIN_HEAT && ions < MIN_IONS && ozone < MIN_OZONE) return room;
            if (room <= 0) return room;
            room--;
        }
        Cell d = delta.computeIfAbsent(to, x -> new Cell());
        d.heatK += heatIn;
        d.ions += ions;
        d.ozonePpm += ozone;
        Cell self = delta.computeIfAbsent(from, x -> new Cell());
        self.heatK -= heatOut;
        self.ions -= ions;
        self.ozonePpm -= ozone;
        return room;
    }

    /** Total ozone of the field, ppm x cells (a mass measure). */
    public double totalOzone() {
        double t = 0;
        for (Cell c : cells.values()) t += c.ozonePpm;
        return t;
    }

    // ------------------------------------------------------------------ keys

    private static final int[] DX = {1, -1, 0, 0, 0, 0}, DY = {0, 0, 1, -1, 0, 0}, DZ = {0, 0, 0, 0, 1, -1};

    private Cell cell(double x, double y, double z) {
        long k = key(x, y, z);
        Cell c = cells.get(k);
        if (c == null) {
            c = new Cell();
            if (cells.size() < MAX_CELLS) cells.put(k, c);
        }
        return c;
    }

    static long key(double x, double y, double z) {
        return pack((int) Math.floor(x / CELL_M), (int) Math.floor(y / CELL_M), (int) Math.floor(z / CELL_M));
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (y & 0xFFF) << 26) | (z & 0x3FFFFFF);
    }

    private static long offset(long k, int dx, int dy, int dz) {
        int x = (int) (k >> 38), y = (int) ((k >> 26) & 0xFFF), z = (int) (k & 0x3FFFFFF);
        x = (x << 6) >> 6;
        z = (z << 6) >> 6;
        return pack(x + dx, y + dy, z + dz);
    }

    /** Centre of the cell containing a point (for visual / debug readouts). */
    public static double[] cellCentre(double x, double y, double z) {
        return new double[]{(Math.floor(x / CELL_M) + 0.5) * CELL_M, (Math.floor(y / CELL_M) + 0.5) * CELL_M,
                (Math.floor(z / CELL_M) + 0.5) * CELL_M};
    }

    private static double sq(double v) { return v * v; }
}

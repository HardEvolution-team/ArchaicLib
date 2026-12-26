package com.electrifiedded.archaiclib.haev.api.ree.arc;

/**
 * Electrical properties of the stuff a discharge can meet between two conductors, and the path model
 * built from them. Pure data; the world glue maps blocks to {@link Material}s and marches the path.
 *
 * <p>A path is split into what it crosses: open air (breaks down by Paschen / streamer–leader laws),
 * <b>dielectrics</b> (stone, glass, dry wood, wool — must be punctured at their dielectric strength,
 * or tracked along their surface at a fraction of it), and <b>conductors</b> (water, wet soil, lava,
 * metal, char — no breakdown needed, they add {@code ρ·L/A} of ohmic resistance). So a spark jumps
 * the air to a puddle and the current then flows through the water; a wooden board between two
 * electrodes holds off a few kV until it chars, after which it conducts and burns.
 */
public final class ArcMedium {

    private ArcMedium() {}

    /**
     * @param resistivity  bulk resistivity, Ω·m (dry state)
     * @param wetResistivity resistivity when wet (rain / waterlogged), Ω·m
     * @param strength     puncture strength, V/m (∞ = never)
     * @param flammable    the hot channel or ohmic heating can set it alight
     */
    public record Material(String name, double resistivity, double wetResistivity, double strength,
                           boolean flammable) {

        /** Conducts well enough that an arc never has to break it down (ionic/metallic path). */
        public boolean conductive(boolean wet) { return resistivity(wet) < CONDUCTIVE_LIMIT; }

        public double resistivity(boolean wet) { return wet ? Math.min(resistivity, wetResistivity) : resistivity; }
    }

    /** Below this resistivity a body conducts instead of needing breakdown, Ω·m. */
    public static final double CONDUCTIVE_LIMIT = 1.0e5;
    /** Effective cross-section of current spreading through a bulk body along a discharge path, m². */
    public static final double SPREAD_AREA_M2 = 0.01;
    /** Surface tracking along a dielectric needs only this fraction of its puncture strength. */
    public static final double TRACKING_FRACTION = 0.12;

    public static final Material AIR = new Material("air", 1e16, 1e16, 3.0e6, false);
    public static final Material WATER = new Material("water", 200, 200, 30e6, false);
    public static final Material SEA_WATER = new Material("sea_water", 0.25, 0.25, 30e6, false);
    public static final Material SOIL = new Material("soil", 300, 40, 1e6, false);
    public static final Material SAND = new Material("sand", 3000, 150, 2e6, false);
    public static final Material CLAY = new Material("clay", 60, 20, 1e6, false);
    public static final Material STONE = new Material("stone", 3e6, 1e4, 8e6, false);
    public static final Material GLASS = new Material("glass", 1e12, 1e12, 10e6, false);
    public static final Material OBSIDIAN = new Material("obsidian", 1e9, 1e9, 15e6, false);
    public static final Material WOOD = new Material("wood", 1e10, 3e4, 4e6, true);
    public static final Material LEAVES = new Material("leaves", 2e3, 500, 1e6, true);
    public static final Material WOOL = new Material("wool", 1e13, 1e5, 3e6, true);
    public static final Material ICE = new Material("ice", 5e5, 5e4, 15e6, false);
    public static final Material SNOW = new Material("snow", 1e5, 2e4, 4e6, false);
    public static final Material LAVA = new Material("lava", 0.3, 0.3, 1e6, true);
    public static final Material METAL = new Material("metal", 1e-7, 1e-7, 1e12, false);
    public static final Material REDSTONE = new Material("redstone", 1e-3, 1e-3, 1e12, false);
    public static final Material CARBON = new Material("char", 0.05, 0.05, 1e5, true);
    public static final Material FLESH = new Material("flesh", 3, 3, 1e6, false);

    /**
     * What a path crosses: air length, dielectric hold-off, ohmic resistance, whether it is open, and
     * {@code airScale} — the mean factor on the breakdown field of that air (1 = ambient; hot or
     * ionised gas from a flame or a recent discharge is less, see {@link AirField#breakdownFactor}).
     */
    public record Path(double airM, double dielectricV, double ohms, boolean blocked, boolean flammable,
                       double airScale) {
        public Path(double airM, double dielectricV, double ohms, boolean blocked, boolean flammable) {
            this(airM, dielectricV, ohms, blocked, flammable, 1.0);
        }

        public static Path air(double lengthM) { return new Path(lengthM, 0, 0, false, false); }

        public Path withAirScale(double scale) {
            return new Path(airM, dielectricV, ohms, blocked, flammable, scale);
        }
    }

    /**
     * Breakdown voltage of a whole path: the air part by the rod-gap law, plus every dielectric's
     * puncture (or tracking) voltage. Conductive parts need none.
     */
    public static double breakdown(Path p, Discharges.Air air) {
        if (p.blocked()) return Double.POSITIVE_INFINITY;
        double v = p.dielectricV();
        if (p.airM() > 1e-6) {
            double scale = Math.max(0.05, Math.min(1, p.airScale()));
            // Hot / ionised gas: the gap behaves like the same gap in proportionally thinner air, but
            // never below the Paschen minimum (no breakdown below ~330 V whatever the gas).
            v += Math.max(ArcPhysics.paschenMinimum(), scale * ArcPhysics.rodGapBreakdown(p.airM(),
                    ArcPhysics.ELECTRODE_RADIUS, air.pressurePa(), air.tempC(), air.absHumidity()));
        }
        return v;
    }

    /** Ohmic resistance of a length of material on a discharge path. */
    public static double pathOhms(Material m, double lengthM, boolean wet) {
        return m.resistivity(wet) * lengthM / SPREAD_AREA_M2;
    }

    /** Dielectric hold-off of a length of material crossed by a discharge (tracking if wet). */
    public static double holdOff(Material m, double lengthM, boolean wet) {
        return m.strength() * lengthM * (wet ? TRACKING_FRACTION : 1.0);
    }

    /**
     * Earth (spreading) resistance of a small electrode of contact radius {@code a} touching a body:
     * a hemisphere into a half-space, {@code ρ/(2πa)}.
     */
    public static double earthOhms(Material m, boolean wet, double contactRadiusM) {
        return m.resistivity(wet) / (2 * Math.PI * Math.max(1e-3, contactRadiusM));
    }
}

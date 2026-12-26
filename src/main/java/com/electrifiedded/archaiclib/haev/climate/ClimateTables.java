package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.api.climate.Calibration;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateModel;
import com.electrifiedded.archaiclib.haev.api.climate.HeatSources;
import com.electrifiedded.archaiclib.haev.api.climate.RoomModel;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemArmor;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The config's string tables, parsed once into fast lookups (identity maps keyed by Block /
 * Material). Rebuilt whenever the config changes ({@link #reload}). Lookups never allocate.
 */
public final class ClimateTables {

    private static volatile ClimateTables current;

    public final Calibration calibration;
    private final Map<Integer, ClimateModel.DimensionProfile> dimensions = new HashMap<>();
    private final Map<Block, HeatSources.Spec> sourceByBlock = new IdentityHashMap<>();
    private final Map<Material, HeatSources.Spec> sourceByMaterial = new IdentityHashMap<>();
    private final Map<Block, double[]> wallByBlock = new IdentityHashMap<>();
    private final Map<Material, double[]> wallByMaterial = new IdentityHashMap<>();
    private final Map<Block, Double> heaterByBlock = new IdentityHashMap<>();
    private final Map<Material, Double> heaterByMaterial = new IdentityHashMap<>();
    private final Map<String, double[]> armorByMaterial = new HashMap<>();

    /** Vanilla materials by lowercase field name ("lava", "rock", "cloth"...). */
    private static final Map<String, Material> MATERIALS = new HashMap<>();
    static {
        for (Field f : Material.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == Material.class) {
                try {
                    MATERIALS.put(f.getName().toLowerCase(Locale.ROOT), (Material) f.get(null));
                } catch (IllegalAccessException ignored) {}
            }
        }
        // MCP names that differ from the natural word.
        alias("cloth", "cloth");
        alias("wool", "cloth");
        alias("fire", "fire");
    }

    private static void alias(String name, String target) {
        Material m = MATERIALS.get(target);
        if (m != null) MATERIALS.putIfAbsent(name, m);
    }

    private ClimateTables() {
        calibration = Calibration.parse(ClimateConfig.environment.calibration);
        for (String e : ClimateConfig.environment.dimensions) {
            int eq = e.indexOf('=');
            if (eq <= 0) continue;
            try {
                dimensions.put(Integer.parseInt(e.substring(0, eq).trim()),
                        ClimateModel.DimensionProfile.parse(e.substring(eq + 1)));
            } catch (NumberFormatException ignored) {}
        }
        for (String e : ClimateConfig.sources.table) {
            int eq = e.indexOf('=');
            if (eq <= 0) continue;
            HeatSources.Spec spec = HeatSources.Spec.parse(e.substring(eq + 1));
            if (spec == null) continue;
            put(e.substring(0, eq).trim(), spec, sourceByBlock, sourceByMaterial);
        }
        for (String e : ClimateConfig.rooms.materials) {
            int eq = e.indexOf('=');
            if (eq <= 0) continue;
            String[] p = e.substring(eq + 1).split(",");
            try {
                double k = Double.parseDouble(p[0].trim());
                double d = p.length > 1 ? Double.parseDouble(p[1].trim()) : 1.0;
                put(e.substring(0, eq).trim(), new double[]{k, d}, wallByBlock, wallByMaterial);
            } catch (NumberFormatException ignored) {}
        }
        for (String e : ClimateConfig.rooms.heaters) {
            int eq = e.indexOf('=');
            if (eq <= 0) continue;
            try {
                put(e.substring(0, eq).trim(), Double.parseDouble(e.substring(eq + 1).trim()),
                        heaterByBlock, heaterByMaterial);
            } catch (NumberFormatException ignored) {}
        }
        for (String e : ClimateConfig.armor.materials) {
            int eq = e.indexOf('=');
            if (eq <= 0) continue;
            String[] p = e.substring(eq + 1).split(",");
            try {
                double clo = Double.parseDouble(p[0].trim());
                double wind = p.length > 1 ? Double.parseDouble(p[1].trim()) : 1;
                double solar = p.length > 2 ? Double.parseDouble(p[2].trim()) : 1;
                double cond = p.length > 3 && Boolean.parseBoolean(p[3].trim()) ? 1 : 0;
                armorByMaterial.put(e.substring(0, eq).trim().toUpperCase(Locale.ROOT),
                        new double[]{clo, wind, solar, cond});
            } catch (NumberFormatException ignored) {}
        }
    }

    private static <V> void put(String key, V value, Map<Block, V> byBlock, Map<Material, V> byMaterial) {
        if (key.startsWith("material:")) {
            Material m = MATERIALS.get(key.substring("material:".length()).toLowerCase(Locale.ROOT));
            if (m != null) byMaterial.put(m, value);
            return;
        }
        Block b = Block.REGISTRY.getObject(new ResourceLocation(key));
        // getObject returns AIR for unknown ids — never map air.
        if (b != null && b != net.minecraft.init.Blocks.AIR) byBlock.put(b, value);
    }

    /** Current tables (built lazily after blocks are registered). */
    public static ClimateTables get() {
        ClimateTables t = current;
        if (t == null) {
            synchronized (ClimateTables.class) {
                if (current == null) current = new ClimateTables();
                t = current;
            }
        }
        return t;
    }

    /** Drop the cached tables so the next {@link #get()} re-parses the config. */
    public static void reload() { current = null; }

    public ClimateModel.DimensionProfile dimension(int dim) {
        return dimensions.getOrDefault(dim, ClimateModel.DimensionProfile.BIOME);
    }

    /** Heat/cold source spec for a block state, or null if thermally neutral. */
    public HeatSources.Spec source(IBlockState state) {
        HeatSources.Spec s = sourceByBlock.get(state.getBlock());
        return s != null ? s : sourceByMaterial.get(state.getMaterial());
    }

    /** {k W/(m·K), thickness m} of a wall block. */
    public double[] wall(IBlockState state) {
        double[] w = wallByBlock.get(state.getBlock());
        if (w == null) w = wallByMaterial.get(state.getMaterial());
        return w != null ? w : new double[]{ClimateConfig.rooms.defaultConductivity, 1.0};
    }

    /** Face conductance (W/K) of a wall block including both films. */
    public double wallConductance(IBlockState state) {
        double[] w = wall(state);
        return RoomModel.faceConductance(w[0], w[1], RoomModel.FACE_AREA,
                ClimateConfig.rooms.insideFilmH, ClimateConfig.rooms.outsideFilmH);
    }

    /** Heater power (W) released by a block inside/at a room. */
    public double heater(IBlockState state) {
        Double w = heaterByBlock.get(state.getBlock());
        if (w == null) w = heaterByMaterial.get(state.getMaterial());
        return w == null ? 0 : w;
    }

    /** {clo per piece, windFactor, solarFactor, conductive(0/1)} for an armor item. */
    public double[] armor(ItemArmor armor) {
        double[] a = armorByMaterial.get(armor.getArmorMaterial().name().toUpperCase(Locale.ROOT));
        if (a != null) return a;
        if (armor instanceof IClothing c) return new double[]{c.clo(), c.windFactor(), 1.0, 0};
        return new double[]{ClimateConfig.armor.defaultClo, 0.8, 1.0, 0};
    }
}

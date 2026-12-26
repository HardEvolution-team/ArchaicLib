package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.api.climate.Atmosphere;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateModel;
import com.electrifiedded.archaiclib.haev.api.climate.HeatSources;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * World glue of the ambient model: samples a handful of cheap values (biome, light, height map,
 * weather, time) and evaluates {@link ClimateModel} + {@link HeatSources}. Results are cached per
 * small region (default 4³ blocks) for a short window, so many queries in one place — a player, the
 * items in their inventory, a wire, crops — cost one sample.
 *
 * <p>Thread model: server thread only (it reads the World). Rooms override the air temperature for
 * positions inside a tracked enclosed room ({@link RoomTracker}).
 */
public final class ClimateService {

    public static final ClimateService INSTANCE = new ClimateService();

    private static final int MAX_CACHED = 8192;

    /** One evaluated spot. {@code air} includes nearby sources (and the room, if inside one). */
    public record Sample(double outsideAir, double air, double baseAir, List<HeatSources.Located> sources,
                         double windMs, double humidity, boolean raining, boolean thundering,
                         int skyLight, boolean inWater, boolean inLava, double solarWm2,
                         boolean inRoom, long tick) {}

    private final Map<Integer, Long2ObjectLinkedOpenHashMap<Sample>> cache = new HashMap<>();

    private ClimateService() {}

    public void clear() { cache.clear(); }

    public void clear(World world) { cache.remove(world.provider.getDimension()); }

    /** Air temperature (°C) at {@code pos}, cached. */
    public double airTemperature(World world, BlockPos pos) {
        return sample(world, pos).air();
    }

    /** Cached full sample of the region containing {@code pos}. */
    public Sample sample(World world, BlockPos pos) {
        int shift = ClimateConfig.environment.cacheRegionShift;
        long key = (((long) (pos.getX() >> shift) & 0x3FFFFFL) << 42)
                | (((long) (pos.getY() >> shift) & 0xFFFFFL) << 22)
                | ((long) (pos.getZ() >> shift) & 0x3FFFFFL);
        Long2ObjectLinkedOpenHashMap<Sample> map =
                cache.computeIfAbsent(world.provider.getDimension(), d -> new Long2ObjectLinkedOpenHashMap<>());
        long now = world.getTotalWorldTime();
        Sample s = map.getAndMoveToLast(key);
        if (s != null && now - s.tick() < ClimateConfig.environment.cacheTicks) return applyRoom(world, pos, s);
        s = compute(world, pos, now);
        map.putAndMoveToLast(key, s);
        while (map.size() > MAX_CACHED) map.removeFirst();
        return applyRoom(world, pos, s);
    }

    private Sample applyRoom(World world, BlockPos pos, Sample s) {
        if (!ClimateConfig.modules.rooms) return s;
        Double room = RoomTracker.INSTANCE.roomTemperatureAt(world, pos);
        if (room == null) return s;
        // Inside a room the air is the room node; local sources still radiate onto bodies.
        return new Sample(s.outsideAir(), room, s.baseAir(), s.sources(), 0.1, s.humidity(), false, false,
                s.skyLight(), s.inWater(), s.inLava(), 0, true, s.tick());
    }

    /** Uncached evaluation (no room override). */
    public Sample compute(World world, BlockPos pos, long tick) {
        Biome biome = world.getBiome(pos);
        boolean nearWater = BiomeDictionary.hasType(biome, BiomeDictionary.Type.OCEAN)
                || BiomeDictionary.hasType(biome, BiomeDictionary.Type.RIVER)
                || BiomeDictionary.hasType(biome, BiomeDictionary.Type.BEACH)
                || BiomeDictionary.hasType(biome, BiomeDictionary.Type.SWAMP);
        IBlockState here = world.getBlockState(pos);
        Material m = here.getMaterial();
        boolean inWater = m == Material.WATER;
        boolean inLava = m == Material.LAVA;
        int sky = world.getLightFor(EnumSkyBlock.SKY, pos);
        int surface = world.getHeight(pos.getX(), pos.getZ());
        int depth = Math.max(0, surface - pos.getY());
        boolean raining = world.isRaining() && world.canSeeSky(pos) && biome.canRain();
        boolean snowing = world.isRaining() && biome.getEnableSnow();
        boolean thundering = world.isThundering() && (raining || snowing);
        ClimateTables tables = ClimateTables.get();

        ClimateModel.Inputs in = new ClimateModel.Inputs(
                biome.getTemperature(pos), biome.getRainfall(), nearWater, world.getWorldTime(),
                SeasonProvider.phase(world), raining || snowing, thundering, sky, depth, pos.getY(),
                inWater, inLava, tables.dimension(world.provider.getDimension()));
        double base = ClimateModel.airTemperature(in, ClimateConfig.environment, ClimateConfig.seasons,
                tables.calibration);

        List<HeatSources.Located> sources = scanSources(world, pos, tables);
        double air = HeatSources.airWithSources(base, sources);

        double wind = ClimateConfig.modules.wind
                ? Atmosphere.windSpeed(sky, pos.getY(), raining, thundering,
                (tick / 200.0) + (pos.getX() + pos.getZ()) * 0.01)
                : 0.2;
        double rh = Atmosphere.relativeHumidity(biome.getRainfall(), raining || snowing, nearWater);

        double solar = 0;
        if (sky >= 15 && world.provider.isSurfaceWorld() && !world.isRaining() && world.canSeeSky(pos)) {
            double elev = Math.cos(world.getCelestialAngle(1.0F) * 2 * Math.PI);
            solar = ClimateConfig.body.solarIrradiance * Math.max(0, elev);
        }
        return new Sample(air, air, base, sources, wind, rh, raining || snowing, thundering, sky,
                inWater, inLava, solar, false, tick);
    }

    /** Nearest-first bounded scan for heat/cold sources. */
    private static List<HeatSources.Located> scanSources(World world, BlockPos pos, ClimateTables tables) {
        int r = ClimateConfig.sources.radius;
        if (r <= 0) return List.of();
        List<HeatSources.Located> out = new ArrayList<>();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int minY = Math.max(0, pos.getY() - r), maxY = Math.min(world.getHeight() - 1, pos.getY() + r);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                mp.setPos(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                if (!world.isBlockLoaded(mp)) continue;
                for (int y = minY; y <= maxY; y++) {
                    mp.setY(y);
                    IBlockState st = world.getBlockState(mp);
                    if (st.getMaterial() == Material.AIR) continue;
                    HeatSources.Spec spec = tables.source(st);
                    if (spec == null) continue;
                    int dy = y - pos.getY();
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > r) continue;
                    out.add(new HeatSources.Located(spec, Math.max(0.3, d)));
                }
            }
        }
        if (out.size() > ClimateConfig.sources.maxSources) {
            out.sort((a, b) -> Double.compare(a.distanceM(), b.distanceM()));
            out = new ArrayList<>(out.subList(0, ClimateConfig.sources.maxSources));
        }
        return out;
    }
}

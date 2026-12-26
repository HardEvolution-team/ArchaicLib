package com.electrifiedded.archaiclib.haev.thermal;

import com.electrifiedded.archaiclib.haev.api.thermal.AmbientModel;
import com.electrifiedded.archaiclib.haev.api.thermal.ITemperature;
import com.electrifiedded.archaiclib.haev.api.thermal.TemperatureCapability;
import com.electrifiedded.archaiclib.haev.api.thermal.ThermalMath;
import com.electrifiedded.archaiclib.haev.api.thermal.ThermalProperties;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The item-temperature simulation, and the whole reason this feature can track <em>every</em> item
 * without a performance cliff. A server-tick singleton on the Forge bus, mirroring
 * {@code EnergyNetworkManager}.
 *
 * <p>Two ideas do the heavy lifting:
 * <ul>
 *   <li><b>Region ambient cache.</b> Ambient temperature is expensive to compute (a block scan for
 *       heat/cold sources), but it barely varies across a small volume and over a second or two. So
 *       it's computed <em>once per 4×4×4 region per refresh window</em> and shared by every item in
 *       that region. Cost scales with <em>occupied regions</em>, not item count — a chest of 64
 *       stacks costs one region sample.</li>
 *   <li><b>Amortized round-robin.</b> Each tick only a bounded slice of item-holders is visited
 *       (some online players, some dropped items), cycling so everything is refreshed on a fixed
 *       cadence. Newton's law in {@link ThermalMath} uses the real elapsed ticks, so a slower visit
 *       cadence is still physically correct — it just updates in bigger, correct steps.</li>
 * </ul>
 * Items already at their region's ambient are marked settled and skipped until the region's ambient
 * moves, so a still, room-temperature inventory costs almost nothing.
 */
public final class TemperatureManager {

    public static final TemperatureManager INSTANCE = new TemperatureManager();

    /** Region = a 4³ block cell (pos >> 2). Ambient is sampled once per region per window. */
    private static final int REGION_SHIFT = 2;
    /** How often (ticks) a region's cached ambient is recomputed. */
    private static final int AMBIENT_REFRESH_TICKS = 20;
    /** Max cached regions per tick pass before LRU eviction (bounds memory). */
    private static final int MAX_CACHED_REGIONS = 4096;
    /** Heat/cold source scan radius, in blocks. Kept small — falloff makes far blocks irrelevant. */
    private static final int SOURCE_SCAN_RADIUS = 4;
    /** How many players' inventories to process per tick (round-robin). */
    private static final int PLAYERS_PER_TICK = 4;
    /** How many dropped items to process per tick (round-robin). */
    private static final int ITEMS_PER_TICK = 64;

    /** One cached region ambient plus the tick it was computed. */
    private record CachedAmbient(double ambient, int computedTick) {}

    private final Long2ObjectLinkedOpenHashMap<CachedAmbient> ambientCache = new Long2ObjectLinkedOpenHashMap<>();
    private int tick;
    private int playerCursor;

    private TemperatureManager() {}

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tick++;

        net.minecraft.server.MinecraftServer server =
                net.minecraftforge.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) return;

        simulatePlayers(server);
        simulateDroppedItems(server);
    }

    // ------------------------------------------------------------------
    // Round-robin over online players' inventories
    // ------------------------------------------------------------------

    private void simulatePlayers(net.minecraft.server.MinecraftServer server) {
        List<EntityPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        if (players.isEmpty()) return;
        for (int n = 0; n < PLAYERS_PER_TICK && n < players.size(); n++) {
            EntityPlayer p = players.get(Math.floorMod(playerCursor++, players.size()));
            World world = p.world;
            if (world.isRemote) continue;
            BlockPos pos = p.getPosition();
            if (!world.isBlockLoaded(pos)) continue;
            double ambient = ambientFor(world, pos);
            // Main inventory + armor + offhand all live in inventory.mainInventory/… — iterate all.
            net.minecraft.entity.player.InventoryPlayer inv = p.inventory;
            stepAll(inv.mainInventory, ambient);
            stepAll(inv.armorInventory, ambient);
            stepAll(inv.offHandInventory, ambient);
        }
    }

    private void stepAll(List<ItemStack> stacks, double ambient) {
        for (ItemStack stack : stacks) stepStack(stack, ambient);
    }

    // ------------------------------------------------------------------
    // Round-robin over dropped EntityItems
    // ------------------------------------------------------------------

    private void simulateDroppedItems(net.minecraft.server.MinecraftServer server) {
        for (World w : server.worlds) {
            if (!(w instanceof WorldServer world)) continue;
            int budget = ITEMS_PER_TICK;
            // by index: RCON commands run on their own thread and may add an entity meanwhile
            List<net.minecraft.entity.Entity> all = world.loadedEntityList;
            for (int i = 0; i < all.size() && budget > 0; i++) {
                net.minecraft.entity.Entity e = all.get(i);
                if (!(e instanceof EntityItem drop)) continue;
                // Stagger by entity id so we don't do them all on the same tick.
                if ((e.getEntityId() + tick) % 4 != 0) continue;
                BlockPos pos = e.getPosition();
                if (!world.isBlockLoaded(pos)) continue;
                stepStack(drop.getItem(), ambientFor(world, pos));
                budget--;
            }
        }
    }

    // ------------------------------------------------------------------
    // Per-stack step
    // ------------------------------------------------------------------

    private void stepStack(ItemStack stack, double ambient) {
        if (stack.isEmpty()) return;
        ITemperature t = stack.getCapability(TemperatureCapability.TEMPERATURE, null);
        if (t == null) return;

        if (!t.isSet()) {                       // first sight: seed to ambient
            t.setCelsius((float) ambient);
            t.setSettled(true);
            return;
        }
        if (t.isSettled() && ThermalMath.isSettled(t.getCelsius(), ambient)) return; // sleeping

        ThermalProperties props = ThermalProperties.forItem(stack.getItem());
        double next = ThermalMath.step(t.getCelsius(), ambient, props, AMBIENT_REFRESH_TICKS);
        t.setCelsius((float) next);
        t.setSettled(ThermalMath.isSettled(next, ambient));
    }

    // ------------------------------------------------------------------
    // Region ambient cache + world sampling
    // ------------------------------------------------------------------

    /** Cached ambient °C for the region containing {@code pos}, recomputed every refresh window. */
    private double ambientFor(World world, BlockPos pos) {
        long key = regionKey(world, pos);
        CachedAmbient cached = ambientCache.getAndMoveToLast(key);
        if (cached != null && tick - cached.computedTick() < AMBIENT_REFRESH_TICKS) {
            return cached.ambient();
        }
        double ambient = sampleAmbient(world, pos);
        ambientCache.putAndMoveToLast(key, new CachedAmbient(ambient, tick));
        while (ambientCache.size() > MAX_CACHED_REGIONS) ambientCache.removeFirst();
        return ambient;
    }

    private static long regionKey(World world, BlockPos pos) {
        long rx = pos.getX() >> REGION_SHIFT, ry = pos.getY() >> REGION_SHIFT, rz = pos.getZ() >> REGION_SHIFT;
        long dim = world.provider.getDimension() & 0xFFL;
        return (dim << 56) ^ (rx & 0xFFFFF) ^ ((ry & 0xFFF) << 20) ^ ((rz & 0xFFFFF) << 32);
    }

    /** Do the expensive sampling: biome, sky, submersion, and a small heat/cold source scan. */
    private static double sampleAmbient(World world, BlockPos pos) {
        // The climate system, when on, is the single source of truth for air temperature.
        if (com.electrifiedded.archaiclib.haev.climate.ClimateSystem.isActive() && com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig.modules.environment) {
            return com.electrifiedded.archaiclib.haev.climate.ClimateService.INSTANCE.airTemperature(world, pos);
        }
        double biomeTemp = world.getBiome(pos).getTemperature(pos);
        boolean sky = world.canSeeSky(pos);
        boolean day = world.isDaytime();
        Material here = world.getBlockState(pos).getMaterial();
        boolean inWater = here == Material.WATER;
        boolean inLava = here == Material.LAVA;

        List<AmbientModel.Source> sources = new ArrayList<>();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int r = SOURCE_SCAN_RADIUS;
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
            if (dx == 0 && dy == 0 && dz == 0) continue;
            mp.setPos(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
            if (!world.isBlockLoaded(mp)) continue;
            double distSq = dx * dx + dy * dy + dz * dz;
            AmbientModel.Source s = sourceFor(world.getBlockState(mp), distSq);
            if (s != null) sources.add(s);
        }
        return AmbientModel.ambient(new AmbientModel.Sample(biomeTemp, sky, day, inWater, inLava, sources));
    }

    /** Map a block to a heat/cold point source (or null if thermally neutral). */
    private static AmbientModel.Source sourceFor(IBlockState state, double distSq) {
        Material m = state.getMaterial();
        if (m == Material.LAVA) return AmbientModel.pointSource(AmbientModel.LAVA_TEMP, 6.0, distSq);
        if (m == Material.FIRE) return AmbientModel.pointSource(600, 3.0, distSq);
        if (m == Material.WATER) return AmbientModel.pointSource(AmbientModel.WATER_BASE_TEMP, 1.5, distSq);
        if (m == Material.ICE || m == Material.PACKED_ICE || m == Material.CRAFTED_SNOW || m == Material.SNOW) {
            return AmbientModel.pointSource(-6, 2.0, distSq);
        }
        net.minecraft.block.Block b = state.getBlock();
        if (b == Blocks.MAGMA) return AmbientModel.pointSource(300, 3.0, distSq);
        if (b == Blocks.LIT_FURNACE) return AmbientModel.pointSource(250, 2.5, distSq);
        if (b == Blocks.GLOWSTONE || b == Blocks.LIT_PUMPKIN) return AmbientModel.pointSource(80, 1.0, distSq);
        if (b == Blocks.TORCH) return AmbientModel.pointSource(120, 1.2, distSq);
        return null;
    }
}

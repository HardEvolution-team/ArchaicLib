package com.electrifiedded.archaiclib.modern.babaika;

import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.SPacketSoundEffect;
import net.minecraft.pathfinding.Path;
import net.minecraft.pathfinding.PathPoint;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.BiomeDictionary;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** CaveDweller.serverTick + util.Timer + Utils: per-dimension spawn and cave-noise timers. */
public class BabaikaSpawner {
    final BabaikaSpec spec;
    final BabaikaConfig cfg;

    BabaikaSpawner(BabaikaSpec spec) { this.spec = spec; this.cfg = spec.cfg; }

    public static final Random RANDOM = new Random();
    public volatile boolean RELOAD_ALL;
    private final Map<Integer, Timer> TIMERS = new HashMap<>();

    public final class Timer {
        public EntityPlayerMP victim;
        public int currentSpawn, currentNoise, targetSpawn, targetNoise;
        int count, countAge;

        Timer() { resetSpawn(); resetNoise(); }

        boolean spawnReached() {
            return isOnSurface(victim) ? currentSpawn >= (int) (targetSpawn * cfg.surface_timer_multiplier) : currentSpawn >= targetSpawn;
        }

        boolean noiseReached() {
            return isOnSurface(victim) ? currentNoise >= (int) (targetNoise * cfg.surface_timer_multiplier) : currentNoise >= targetNoise;
        }

        void resetNoise() {
            currentNoise = 0;
            targetNoise = between(cfg.reset_noise_min, cfg.reset_noise_max);
        }

        void resetSpawn() {
            currentSpawn = 0;
            targetSpawn = RANDOM.nextDouble() <= cfg.can_spawn_cooldown_chance ? cfg.can_spawn_cooldown * 20
                    : between(cfg.can_spawn_min, cfg.can_spawn_max);
        }

        private int between(int a, int b) {
            int min = Math.min(a, b) * 20, max = (Math.max(a, b) + 1) * 20;
            return min + RANDOM.nextInt(Math.max(1, max - min));
        }

        @Override
        public String toString() {
            return (victim != null ? victim.getName() : "NONE") + " | " + currentSpawn + "/" + targetSpawn + " | " + currentNoise + "/" + targetNoise;
        }
    }

    public Timer timer(int dim) { return TIMERS.get(dim); }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (RELOAD_ALL) { TIMERS.clear(); RELOAD_ALL = false; }
        for (int dim : cfg.dimension_whitelist) {
            WorldServer w = DimensionManager.getWorld(dim);
            if (w == null) continue;
            handle(w, TIMERS.computeIfAbsent(dim, d -> new Timer()));
        }
    }

    private void handle(WorldServer w, Timer t) {
        List<EntityPlayerMP> players = new ArrayList<>();
        for (EntityPlayer p : w.playerEntities) if (p instanceof EntityPlayerMP && isRelevantPlayer(p)) players.add((EntityPlayerMP) p);
        if (players.isEmpty()) return;
        if (t.victim == null || !players.contains(t.victim)) t.victim = players.get(RANDOM.nextInt(players.size()));

        // the original counted every tick; a 1 s cache is plenty (spawns themselves bump it)
        if (t.countAge-- <= 0) {
            t.count = 0;
            for (Entity en : w.loadedEntityList) if (en instanceof EntityBabaika && !en.isDead) t.count++;
            t.countAge = 20;
        }
        int count = t.count;
        t.currentSpawn++;
        t.currentNoise++;
        // smart AI: mining, fighting and running down there bring it sooner
        if (cfg.smart_ai && t.victim != null && count == 0 && t.victim.ticksExisted % 20 == 0)
            t.currentSpawn += (int) (20 * Math.min(2f, com.electrifiedded.archaiclib.modern.horror.Hearing.loudness(t.victim, 20)));
        if (t.noiseReached() && (count > 0 || t.currentSpawn >= cfg.can_spawn_max * 20 / 2)) {
            if (cfg.only_play_noise_to_target) { if (t.victim != null) caveSound(t.victim); }
            else players.forEach(this::caveSound);
            t.resetNoise();
        }
        if (t.spawnReached() && count < cfg.maximum_amount && RANDOM.nextDouble() <= cfg.spawn_chance_per_tick && t.victim != null) {
            // the original plays the noise to every player of the level here, relevant or not
            for (EntityPlayer p : w.playerEntities) if (p instanceof EntityPlayerMP) caveSound((EntityPlayerMP) p);
            t.resetNoise();
            EntityBabaika cd = trySpawn(t.victim, w, new BlockPos(t.victim), 40, 35, 6);
            if (cd != null) {
                cd.setInvisible(true);
                cd.hasSpawned = true;
                t.count++;
                t.resetSpawn();
            } else t.victim = null;
        }
    }

    public void speedUpTimers(int dim, int spawnDelta, int noiseDelta) {
        Timer t = TIMERS.get(dim);
        if (t != null) { t.currentSpawn += spawnDelta; t.currentNoise += noiseDelta; }
    }

    // ---- sounds sent to one player only (the original's CaveSound packet, played at the player) ----

    public void caveSound(EntityPlayerMP p) {
        String n = spec.CAVE_NOISE[RANDOM.nextInt(spec.CAVE_NOISE.length)];
        if (!cfg.smart_ai) { playTo(p, n, SoundCategory.AMBIENT, 2f, 1f); return; }
        // smart AI: the noise comes from where the creature is (or from somewhere in the dark around you)
        EntityBabaika near = null;
        double best = 96 * 96;
        for (Entity en : p.world.loadedEntityList)
            if (en instanceof EntityBabaika && ((EntityBabaika) en).spec == spec && !en.isDead && en.getDistanceSq(p) < best) { best = en.getDistanceSq(p); near = (EntityBabaika) en; }
        double dx, dz;
        if (near != null) { dx = near.posX - p.posX; dz = near.posZ - p.posZ; }
        else { double a = RANDOM.nextDouble() * Math.PI * 2; dx = Math.cos(a); dz = Math.sin(a); }
        double len = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz)), d = Math.min(10, near != null ? len : 10);
        playAt(p, n, SoundCategory.AMBIENT, p.posX + dx / len * d, p.posY + 1, p.posZ + dz / len * d, 2f, 1f);
    }

    public void playTo(EntityPlayerMP p, String name, SoundCategory cat, float vol, float pitch) {
        playAt(p, name, cat, p.posX, p.posY, p.posZ, vol, pitch);
    }

    public void playAt(EntityPlayerMP p, String name, SoundCategory cat, double x, double y, double z, float vol, float pitch) {
        SoundEvent ev = SoundEvent.REGISTRY.getObject(new ResourceLocation(spec.modid, name));
        if (ev == null) { BabaikaFactory.LOG.error("Sound [{}] is not registered", name); return; }
        p.connection.sendPacket(new SPacketSoundEffect(ev, cat, x, y, z, vol, pitch));
    }

    // ---- Utils ----

    /** Utils.isValidTarget (upstream 1.6): any living entity, players only outside creative/spectator; Goatman: players only */
    public boolean isValidTarget(Entity e) {
        if (!spec.UPSTREAM_16) return isValidPlayer(e);
        if (!(e instanceof net.minecraft.entity.EntityLivingBase) || !e.isEntityAlive()) return false;
        if (!cfg.target_invisible && e.isInvisible()) return false;
        return !(e instanceof EntityPlayer) || !((EntityPlayer) e).capabilities.isCreativeMode && !((EntityPlayer) e).isSpectator();
    }

    public boolean isValidPlayer(Entity e) {
        if (!(e instanceof EntityPlayer)) return false;
        EntityPlayer p = (EntityPlayer) e;
        if (!p.isEntityAlive()) return false;
        if (!cfg.target_invisible && p.isInvisible()) return false;
        return !p.capabilities.isCreativeMode && !p.isSpectator();
    }

    public boolean isOnSurface(Entity e) {
        if (e == null || e.world.isRemote) return false;
        BlockPos pos = new BlockPos(e);
        if (e.world.canSeeSky(pos)) return true;
        // 1.12 has no cave biomes (minecraft:is_cave / is_underground)
        return e.world.getLightFor(EnumSkyBlock.SKY, pos) - e.world.getSkylightSubtracted() > 0;
    }

    private boolean isRelevantPlayer(EntityPlayer p) {
        if (!isValidPlayer(p)) return false;
        if (p.posY > cfg.spawn_height) return false;
        World w = p.world;
        BlockPos pos = new BlockPos(p);
        int sky = w.getLightFor(EnumSkyBlock.SKY, pos) - w.getSkylightSubtracted();
        float sun = w.getCelestialAngleRadians(1f);
        if (sky > 0) {
            float f1 = sun < (float) Math.PI ? 0f : (float) (Math.PI * 2);
            sun += (f1 - sun) * 0.2f;
            sky = Math.round(sky * MathHelper.cos(sun));
        }
        sky = MathHelper.clamp(sky, 0, 15);
        if (sky > cfg.sky_light_level) return false;
        if (w.getLightFor(EnumSkyBlock.BLOCK, pos) > cfg.block_light_level) return false;
        if (isOnSurface(p)) return cfg.allow_surface_spawn && isInValidBiome(p);
        return true;
    }

    public boolean isInValidBiome(Entity e) {
        Biome b = e.world.getBiome(new BlockPos(e));
        boolean in = false;
        for (String s : cfg.surface_biomes) {
            if (s.startsWith("#")) {
                BiomeDictionary.Type type = BiomeDictionary.Type.getType(s.substring(1).toUpperCase(java.util.Locale.ROOT));
                if (BiomeDictionary.hasType(b, type)) { in = true; break; }
            } else if (b.getRegistryName() != null && b.getRegistryName().toString().equals(s)) { in = true; break; }
        }
        return cfg.surface_biomes_is_whitelist == in;
    }

    /** Utils.trySpawnMob with SpawnUtil.Strategy.ON_TOP_OF_COLLIDER */
    public EntityBabaika trySpawn(Entity victim, WorldServer w, BlockPos center, int attempts, int xz, int dy) {
        for (int i = 0; i < attempts; i++) {
            int ox = MathHelper.getInt(w.rand, -xz, xz), oz = MathHelper.getInt(w.rand, -xz, xz);
            BlockPos pos = onTopOfCollider(w, center.add(ox, dy, oz), dy);
            if (pos == null || !w.getWorldBorder().contains(pos)) continue;
            EntityBabaika e = spec.create(w);
            e.setLocationAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, w.rand.nextFloat() * 360f, 0);
            if (e.getBlockPathWeight(pos) >= 0 && e.isNotColliding()) {
                boolean ok = w.getClosestPlayerToEntity(e, cfg.spawn_distance) == null;
                // smart AI: never appear where a player is looking
                if (ok && cfg.smart_ai) ok = !com.electrifiedded.archaiclib.modern.horror.StalkerSense.exposed(w, pos, e.height, 64, 85);
                if (ok && cfg.check_path_to_spawn) {
                    ok = canReach(e.getNavigator().getPathToEntityLiving(victim), victim);
                    // Hydra: a close spawn is accepted without a path
                    if (!ok && spec.STALKER) ok = e.getDistance(victim) <= 30 && Math.abs(pos.getY() - victim.posY) <= 10;
                }
                if (ok) {
                    e.getNavigator().clearPath();
                    e.onInitialSpawn(w.getDifficultyForLocation(pos), null);
                    w.spawnEntity(e);
                    return e;
                }
            }
        }
        BabaikaFactory.LOG.debug("Could not pass the spawn checks, target: [{}]", victim);
        return null;
    }

    boolean canReach(Path path, Entity to) {
        if (path == null) return false;
        PathPoint end = path.getFinalPathPoint();
        if (end == null) return false;
        BlockPos t = new BlockPos(to);
        return Math.abs(end.x - t.getX()) + Math.abs(end.y - t.getY()) + Math.abs(end.z - t.getZ()) <= 1;
    }

    /** scan down from top through 2*dy+1 blocks: first solid-topped block with a free block above it */
    private BlockPos onTopOfCollider(World w, BlockPos top, int dy) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(top);
        IBlockState above = w.getBlockState(p);
        for (int k = dy; k >= -dy; k--) {
            p.move(EnumFacing.DOWN);
            IBlockState cur = w.getBlockState(p);
            if (above.getCollisionBoundingBox(w, p.up()) == null && cur.isSideSolid(w, p, EnumFacing.UP)) return p.up();
            above = cur;
        }
        return null;
    }
}

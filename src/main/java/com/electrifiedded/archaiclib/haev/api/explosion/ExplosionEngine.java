package com.electrifiedded.archaiclib.haev.api.explosion;

import net.minecraft.entity.Entity;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Fair server-tick job queue. Workers only read section snapshots and produce propagation/plans. */
public final class ExplosionEngine {
    public static final ExplosionEngine INSTANCE = new ExplosionEngine();
    /** Shared budget across all charges, not a separate allowance for each job. */
    public static volatile long tickBudgetNanos = 12_000_000L;
    public static volatile int maxChunkLoadsPerTick = 8;
    private final ArrayDeque<ExplosionJob> jobs = new ArrayDeque<>();
    private ExplosionEngine() {}

    ExplosionHandle enqueue(WorldServer world, Vec3d center, ExplosionSpec spec) {
        ExplosionJob job = new ExplosionJob(world, center, spec);
        jobs.addLast(job);
        return job.handle;
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long deadline = System.nanoTime() + Math.max(1, tickBudgetNanos);
        int count = jobs.size();
        int loads = Math.max(0, maxChunkLoadsPerTick);
        while (count-- > 0 && !jobs.isEmpty() && System.nanoTime() < deadline) {
            ExplosionJob job = jobs.removeFirst();
            try {
                job.tick(deadline, loads);
                // At most one snapshot job receives this tick's load allowance.
                if (job.handle.state() == ExplosionHandle.State.SNAPSHOT || job.handle.state() == ExplosionHandle.State.SOLVING) loads = 0;
            } catch (Exception error) {
                job.handle.failure = error;
                job.handle.state = ExplosionHandle.State.FAILED;
                com.electrifiedded.archaiclib.haev.HaevModule.LOGGER.error("Explosion {} failed", job.handle.id(), error);
            }
            if (!job.handle.isDone()) jobs.addLast(job);
        }
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) return;
        jobs.removeIf(job -> {
            if (job.world != event.getWorld()) return false;
            job.handle.cancel(); job.handle.state = ExplosionHandle.State.CANCELLED;
            return true;
        });
    }

    private static final class ExplosionJob {
        final WorldServer world;
        final Vec3d center;
        final ExplosionSpec spec;
        final ExplosionHandle handle = new ExplosionHandle();
        final Set<UUID> hit = new HashSet<>();
        final long seed;
        ResistanceGrid grid;
        BlockApplier applier;
        CompletableFuture<Void> work;
        long startTick;
        double lastArrival;
        int entityCursor;
        double entityScanStart;
        int damaged;
        float totalDamage;

        ExplosionJob(WorldServer world, Vec3d center, ExplosionSpec spec) {
            this.world = world; this.center = center; this.spec = spec; seed = world.rand.nextLong();
        }

        void tick(long deadline, int loads) {
            if (handle.cancelled()) {
                if (handle.state == ExplosionHandle.State.APPLYING && !applier.cancel(world, deadline)) return;
                handle.state = ExplosionHandle.State.CANCELLED;
                return;
            }
            switch (handle.state) {
                case QUEUED -> {
                    grid = new ResistanceGrid(world, center, spec);
                    startTick = world.getTotalWorldTime(); // wave clock runs from detonation, applying catches up
                    // Effects start at detonation; the snapshot of a large charge can take seconds of loading.
                    ExplosionFxNetwork.send(world, new ExplosionFxMessage(center.x, center.y, center.z,
                            (float) spec.yieldTons(), (float) grid.radius, seed));
                    handle.state = ExplosionHandle.State.SNAPSHOT;
                }
                case SNAPSHOT -> {
                    if (grid.capture(deadline, loads)) {
                        applier = new BlockApplier(grid, center, spec, seed);
                        work = CompletableFuture.runAsync(() -> { grid.solve(); applier.prepare(); }, ExplosionThreads.POOL);
                        handle.state = ExplosionHandle.State.SOLVING;
                    }
                }
                case SOLVING -> {
                    if (!work.isDone()) return;
                    work.join(); // Publication fence; no server thread waiting on an unfinished solve.
                    lastArrival = 1.25 * grid.radius / 343.0;
                    handle.state = ExplosionHandle.State.APPLYING;
                }
                case APPLYING -> {
                    double elapsed = (world.getTotalWorldTime() - startTick) / 20.0;
                    long entityDeadline = Math.min(deadline, System.nanoTime() + Math.max(1, (deadline - System.nanoTime()) / 4));
                    boolean scanned = !spec.damageEntities() || damage(elapsed, entityDeadline);
                    if (applier.tick(world, elapsed, deadline) && scanned && elapsed > lastArrival + 0.1)
                    {
                        handle.state = ExplosionHandle.State.COMPLETE;
                        com.electrifiedded.archaiclib.haev.HaevModule.LOGGER.info(
                                "Explosion at {} {} {} by {}: radius {}, {} blocks broken, {} entities hit, {} damaged ({} total)",
                                (int) Math.floor(center.x), (int) Math.floor(center.y), (int) Math.floor(center.z),
                                spec.source() == null ? "-" : spec.source().getName(), (float) grid.radius,
                                applier.broken, hit.size(), damaged, totalDamage);
                    }
                }
                default -> { }
            }
        }

        boolean damage(double elapsed, long deadline) {
            // Iterate loaded entities only; never load terrain for an entity query.
            if (entityCursor == 0) entityScanStart = elapsed;
            while (entityCursor < world.loadedEntityList.size()) {
                if (System.nanoTime() >= deadline) return false;
                Entity entity = world.loadedEntityList.get(entityCursor++);
                if (entity.isDead || hit.contains(entity.getUniqueID()) || entity.isImmuneToExplosions()) continue;
                double dx = entity.posX - center.x, dy = entity.posY + entity.getEyeHeight() - center.y, dz = entity.posZ - center.z;
                double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (distance > grid.radius) continue;
                double arrival = grid.arrival(entity.posX, entity.posY + entity.getEyeHeight(), entity.posZ);
                if (!Double.isFinite(arrival)) continue;
                lastArrival = Math.max(lastArrival, arrival);
                if (arrival > elapsed) continue;
                hit.add(entity.getUniqueID());
                float pressure = grid.pressure(entity.posX, entity.posY + entity.getEyeHeight(), entity.posZ);
                if (pressure <= 0) continue;
                DamageSource source = spec.source() == null ? new DamageSource("explosion").setExplosion()
                        : DamageSource.causeExplosionDamage(spec.source() instanceof net.minecraft.entity.EntityLivingBase living ? living : null);
                try {
                    float amount = (float) Math.min(1000, pressure * 0.8);
                    if (entity.attackEntityFrom(source, amount)) { damaged++; totalDamage += amount; }
                } catch (Exception error) {
                    ResistanceGrid.warnOnce(entity.getClass(), "attackEntityFrom", error);
                }
                if (distance > 1.0e-6) {
                    double strength = Math.min(4, Math.sqrt(pressure) * 0.08);
                    entity.motionX += dx / distance * strength; entity.motionY += dy / distance * strength;
                    entity.motionZ += dz / distance * strength; entity.velocityChanged = true;
                }
            }
            entityCursor = 0;
            // A scan spanning several ticks may have skipped not-yet-arrived cells at its start.
            // Require a complete post-front pass before declaring the entity work finished.
            return entityScanStart > lastArrival + 0.1;
        }
    }
}

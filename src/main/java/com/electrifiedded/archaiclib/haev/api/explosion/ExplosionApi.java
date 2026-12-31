package com.electrifiedded.archaiclib.haev.api.explosion;

import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;
import java.util.Objects;

/** Server entry point. Call on the world's server thread; work is staged across later ticks. */
public final class ExplosionApi {
    private ExplosionApi() {}

    public static ExplosionHandle detonate(WorldServer world, Vec3d center, ExplosionSpec spec) {
        Objects.requireNonNull(world); Objects.requireNonNull(center); Objects.requireNonNull(spec);
        if (!world.getMinecraftServer().isCallingFromMinecraftThread())
            throw new IllegalStateException("Detonate on the server thread");
        if (!Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)
                || center.y < 0 || center.y >= 256 || Math.abs(center.x) + spec.radius() > 30_000_000
                || Math.abs(center.z) + spec.radius() > 30_000_000)
            throw new IllegalArgumentException("Explosion outside world bounds");
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.EXPLOSIONS) return PlainExplosion.detonate(world, center, spec);
        return ExplosionEngine.INSTANCE.enqueue(world, center, spec);
    }
}

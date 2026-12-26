package com.electrifiedded.archaiclib.haev.api.explosion;

import net.minecraft.entity.Entity;

/** Immutable charge settings; yield is measured in metric tons of TNT. */
public record ExplosionSpec(double yieldTons, boolean breakBlocks, boolean fire, boolean damageEntities,
                            Entity source, int maxRadiusOverride) {
    public ExplosionSpec {
        if (!Double.isFinite(yieldTons) || yieldTons <= 0 || yieldTons > Float.MAX_VALUE)
            throw new IllegalArgumentException("yieldTons must be finite and positive");
        if (maxRadiusOverride < 0) throw new IllegalArgumentException("negative radius override");
    }

    public static ExplosionSpec ofTnt(double tons) { return new ExplosionSpec(tons, true, false, true, null, 0); }
    public static ExplosionSpec ofKilotons(double kilotons) { return ofTnt(kilotons * 1000); }
    public double radius() { return maxRadiusOverride > 0 ? maxRadiusOverride : 8.0 * Math.cbrt(yieldTons); }
}

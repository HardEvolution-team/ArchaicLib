package com.electrifiedded.archaiclib.haev.api.explosion;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.SPacketExplosion;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Explosion;
import net.minecraft.world.WorldServer;

/** Stands in for {@link ExplosionEngine} while it is switched off. */
final class PlainExplosion {
    private PlainExplosion() {}

    /** Past this the 16x16x16 rays of the game leave gaps, and it gets slow. */
    private static final float MAX_SIZE = 32;

    // Not World.newExplosion: mods that replace ordinary explosions with the engine would send it back here forever.
    static ExplosionHandle detonate(WorldServer world, Vec3d center, ExplosionSpec spec) {
        float size = (float) Math.min(MAX_SIZE, spec.radius() / 2); // an explosion of the game hurts up to twice its size
        Explosion explosion = new Explosion(world, spec.source(), center.x, center.y, center.z, size, spec.fire(), spec.breakBlocks());
        explosion.doExplosionA();
        explosion.doExplosionB(false);
        if (!spec.breakBlocks()) explosion.clearAffectedBlockPositions();
        for (EntityPlayer player : world.playerEntities) {
            if (player instanceof EntityPlayerMP mp && player.getDistanceSq(center.x, center.y, center.z) < 4096)
                mp.connection.sendPacket(new SPacketExplosion(center.x, center.y, center.z, size,
                        explosion.getAffectedBlockPositions(), explosion.getPlayerKnockbackMap().get(player)));
        }
        ExplosionHandle handle = new ExplosionHandle();
        handle.state = ExplosionHandle.State.COMPLETE;
        return handle;
    }
}

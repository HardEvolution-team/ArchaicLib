package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.tileentity.TileEntity;

/**
 * A world that exists only on a screen (scenes of Ponder). Its "server" side hands changed tiles over to its own client
 * side; no networks of rotation are built in it, speeds are set from outside.
 */
public interface IRelayWorld {
    /** the tile has changed and wants to be sent */
    void relay(TileEntity t);
    /** a particle of the client, for this world only */
    void particle(Object p);
    /** on the client: into the scene if it is one, or else into the game */
    static void addParticle(net.minecraft.world.World w, Object p) {
        if (w instanceof IRelayWorld) ((IRelayWorld) w).particle(p);
        else ParticlesOfGame.add(p);
    }
    final class ParticlesOfGame { private ParticlesOfGame() {} static void add(Object p) { net.minecraft.client.Minecraft.getMinecraft().effectRenderer.addEffect((net.minecraft.client.particle.Particle) p); } }
}
